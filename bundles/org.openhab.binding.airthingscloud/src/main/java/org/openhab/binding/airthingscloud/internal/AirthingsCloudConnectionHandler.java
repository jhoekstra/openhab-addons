/*
 * Copyright (c) 2010-2026 Contributors to the openHAB project
 *
 * See the NOTICE file(s) distributed with this work for additional
 * information.
 *
 * This program and the accompanying materials are made available under the
 * terms of the Eclipse Public License 2.0 which is available at
 * http://www.eclipse.org/legal/epl-2.0
 *
 * SPDX-License-Identifier: EPL-2.0
 */
package org.openhab.binding.airthingscloud.internal;

import static org.openhab.binding.airthingscloud.internal.AirthingsCloudBindingConstants.*;

import java.io.IOException;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Set;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

import org.eclipse.jdt.annotation.NonNullByDefault;
import org.eclipse.jdt.annotation.Nullable;
import org.eclipse.jetty.client.HttpClient;
import org.eclipse.jetty.client.api.ContentResponse;
import org.eclipse.jetty.http.HttpHeader;
import org.eclipse.jetty.http.HttpMethod;
import org.eclipse.jetty.http.HttpStatus;
import org.openhab.core.auth.client.oauth2.AccessTokenResponse;
import org.openhab.core.auth.client.oauth2.OAuthClientService;
import org.openhab.core.auth.client.oauth2.OAuthException;
import org.openhab.core.auth.client.oauth2.OAuthFactory;
import org.openhab.core.auth.client.oauth2.OAuthResponseException;
import org.openhab.core.thing.Bridge;
import org.openhab.core.thing.ChannelUID;
import org.openhab.core.thing.Thing;
import org.openhab.core.thing.ThingStatus;
import org.openhab.core.thing.ThingStatusDetail;
import org.openhab.core.thing.binding.BaseBridgeHandler;
import org.openhab.core.thing.binding.ThingHandlerService;
import org.openhab.core.types.Command;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import com.google.gson.Gson;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParseException;

/**
 * The {@link AirthingsCloudConnectionHandler} is responsible for handling the connection to the
 * Airthings API. It obtains an access token via the OAuth2 client credentials grant and periodically
 * triggers its device things to refresh.
 *
 * @author Frieso Aeschbacher - Initial contribution
 */
@NonNullByDefault
public class AirthingsCloudConnectionHandler extends BaseBridgeHandler {

    private static final int REQUEST_TIMEOUT_SEC = 30;
    private static final int REINITIALIZATION_DELAY_SEC = 120;
    /** Fetch a new token this many seconds before the current one expires. */
    private static final int TOKEN_EXPIRY_BUFFER_SEC = 60;
    private static final int MIN_REFRESH_INTERVAL_SEC = 60;
    private static final String BEARER = "Bearer ";

    private final Logger logger = LoggerFactory.getLogger(AirthingsCloudConnectionHandler.class);
    private final OAuthFactory oAuthFactory;
    private final HttpClient httpClient;
    private final Gson gson = new Gson();

    private @Nullable OAuthClientService oAuthClientService;
    private @Nullable AccessTokenResponse accessToken;
    private @Nullable ScheduledFuture<?> pollingJob;
    private @Nullable ScheduledFuture<?> reinitializationJob;
    private int refreshInterval = 600;

    public AirthingsCloudConnectionHandler(Bridge thing, OAuthFactory oAuthFactory, HttpClient httpClient) {
        super(thing);
        this.oAuthFactory = oAuthFactory;
        this.httpClient = httpClient;
    }

    @Override
    public void initialize() {
        AirthingsCloudConfiguration config = getConfigAs(AirthingsCloudConfiguration.class);
        if (config.client_id.isBlank() || config.client_secret.isBlank()) {
            updateStatus(ThingStatus.OFFLINE, ThingStatusDetail.CONFIGURATION_ERROR,
                    "Client ID and client secret must be configured");
            return;
        }
        refreshInterval = Math.max(config.refresh_interval, MIN_REFRESH_INTERVAL_SEC);
        logger.debug("Initializing bridge {} with client ID {} and refresh interval {}s", getThing().getUID(),
                config.client_id, refreshInterval);

        accessToken = null;
        oAuthClientService = oAuthFactory.createOAuthClientService(getThing().getUID().getAsString(), TOKEN_URL,
                AUTH_URL, config.client_id, config.client_secret, SCOPE, false);

        updateStatus(ThingStatus.UNKNOWN);
        scheduler.execute(this::connect);
    }

    private void connect() {
        try {
            getAccessToken();
        } catch (AirthingsCloudException e) {
            logger.debug("Authentication against the Airthings API failed: {}", e.getMessage());
            updateStatus(ThingStatus.OFFLINE, ThingStatusDetail.COMMUNICATION_ERROR, e.getMessage());
            scheduleReinitialize();
            return;
        }
        updateStatus(ThingStatus.ONLINE);
        startPolling();
    }

    /*
     * Device things fetch their data themselves when they come online, so the first poll
     * only happens after one interval.
     */
    private synchronized void startPolling() {
        stopPolling();
        pollingJob = scheduler.scheduleWithFixedDelay(this::refreshDevices, refreshInterval, refreshInterval,
                TimeUnit.SECONDS);
    }

    private synchronized void stopPolling() {
        ScheduledFuture<?> job = pollingJob;
        if (job != null) {
            job.cancel(true);
            pollingJob = null;
        }
    }

    private void refreshDevices() {
        for (Thing thing : getThing().getThings()) {
            if (thing.getHandler() instanceof AirthingsCloudThingsHandler deviceHandler) {
                deviceHandler.refresh();
            }
        }
    }

    private synchronized void scheduleReinitialize() {
        ScheduledFuture<?> job = reinitializationJob;
        if (job != null && !job.isDone()) {
            logger.debug("Reconnect already scheduled in {}s", job.getDelay(TimeUnit.SECONDS));
            return;
        }
        reinitializationJob = scheduler.schedule(this::connect, REINITIALIZATION_DELAY_SEC, TimeUnit.SECONDS);
    }

    private synchronized void stopReinitialize() {
        ScheduledFuture<?> job = reinitializationJob;
        if (job != null) {
            job.cancel(true);
            reinitializationJob = null;
        }
    }

    /**
     * Returns a valid access token. The client credentials grant has no refresh token, so a new
     * token is requested whenever the current one is missing or about to expire.
     */
    private synchronized String getAccessToken() throws AirthingsCloudException {
        AccessTokenResponse token = accessToken;
        String tokenValue = token != null ? token.getAccessToken() : null;
        if (token != null && tokenValue != null && !token.isExpired(Instant.now(), TOKEN_EXPIRY_BUFFER_SEC)) {
            return tokenValue;
        }
        OAuthClientService service = oAuthClientService;
        if (service == null) {
            throw new AirthingsCloudException("OAuth client not initialized");
        }
        try {
            token = service.getAccessTokenByClientCredentials(SCOPE);
        } catch (OAuthResponseException e) {
            throw new AirthingsCloudException("Token request rejected: " + e.getError(), e);
        } catch (OAuthException | IOException e) {
            throw new AirthingsCloudException("Token request failed: " + e.getMessage(), e);
        }
        tokenValue = token.getAccessToken();
        if (tokenValue == null || tokenValue.isBlank()) {
            throw new AirthingsCloudException("Token response contains no access token");
        }
        logger.debug("Obtained new access token, expires in {}s", token.getExpiresIn());
        accessToken = token;
        return tokenValue;
    }

    private synchronized void invalidateAccessToken() {
        accessToken = null;
    }

    /**
     * Returns all devices registered with the Airthings account.
     */
    public List<JsonObject> getDevices() throws AirthingsCloudException {
        JsonObject response = getJson("");
        JsonElement devices = response.get("devices");
        List<JsonObject> result = new ArrayList<>();
        if (devices instanceof JsonArray array) {
            for (JsonElement device : array) {
                if (device.isJsonObject()) {
                    logger.debug("Device: {}", device);
                    result.add(device.getAsJsonObject());
                }
            }
        }
        return result;
    }

    /**
     * Returns the latest samples of a device.
     */
    public AirthingsLatestSamples getLatestSamples(String deviceId) throws AirthingsCloudException {
        JsonObject response = getJson("/" + deviceId + "/latest-samples");
        JsonElement data = response.get("data");
        if (data == null || !data.isJsonObject()) {
            throw new AirthingsCloudException("Response contains no data for device " + deviceId);
        }
        AirthingsLatestSamples samples = gson.fromJson(data, AirthingsLatestSamples.class);
        if (samples == null) {
            throw new AirthingsCloudException("Response contains no data for device " + deviceId);
        }
        return samples;
    }

    /*
     * GET a path below the devices endpoint. On HTTP 401 the token is discarded and the
     * request is retried once with a fresh token.
     */
    private JsonObject getJson(String path) throws AirthingsCloudException {
        ContentResponse response = sendGet(path, getAccessToken());
        if (response.getStatus() == HttpStatus.UNAUTHORIZED_401) {
            logger.debug("Access token rejected, requesting a new one");
            invalidateAccessToken();
            response = sendGet(path, getAccessToken());
        }
        int status = response.getStatus();
        String body = response.getContentAsString();
        logger.trace("GET {}{} -> {}: {}", API_URL, path, status, body);
        if (status != HttpStatus.OK_200) {
            if (status == HttpStatus.UNAUTHORIZED_401) {
                invalidateAccessToken();
            }
            throw new AirthingsCloudException("HTTP " + status + " " + response.getReason() + " for " + API_URL + path);
        }
        try {
            JsonObject json = gson.fromJson(body, JsonObject.class);
            if (json == null) {
                throw new AirthingsCloudException("Empty response for " + API_URL + path);
            }
            return json;
        } catch (JsonParseException e) {
            throw new AirthingsCloudException("Invalid JSON response: " + e.getMessage(), e);
        }
    }

    /*
     * Sends the GET and retries once when the connection fails with an I/O error. Such errors are
     * typically caused by a pooled keep-alive connection that the server already closed between polls.
     * Timeouts are not retried.
     */
    private ContentResponse sendGet(String path, String token) throws AirthingsCloudException {
        try {
            return doSendGet(path, token);
        } catch (ExecutionException e) {
            if (!(e.getCause() instanceof IOException)) {
                throw new AirthingsCloudException("Request failed: " + e.getMessage(), e);
            }
            logger.debug("Connection error for {}{} ({}), retrying once", API_URL, path, e.getMessage());
            try {
                return doSendGet(path, token);
            } catch (ExecutionException e2) {
                throw new AirthingsCloudException("Request failed: " + e2.getMessage(), e2);
            }
        }
    }

    /*
     * All Jetty client API usage is kept in this method.
     */
    private ContentResponse doSendGet(String path, String token) throws AirthingsCloudException, ExecutionException {
        try {
            return httpClient.newRequest(API_URL + path).method(HttpMethod.GET)
                    .header(HttpHeader.AUTHORIZATION, BEARER + token).header(HttpHeader.ACCEPT, "application/json")
                    .timeout(REQUEST_TIMEOUT_SEC, TimeUnit.SECONDS).send();
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new AirthingsCloudException("Request interrupted", e);
        } catch (TimeoutException e) {
            throw new AirthingsCloudException("Request timed out: " + e.getMessage(), e);
        }
    }

    @Override
    public void handleCommand(ChannelUID channelUID, Command command) {
        // The bridge has no channels
    }

    @Override
    public Collection<Class<? extends ThingHandlerService>> getServices() {
        return Set.of(AirthingsCloudDiscoveryService.class);
    }

    @Override
    public void dispose() {
        stopReinitialize();
        stopPolling();
        accessToken = null;
        oAuthClientService = null;
        // Remove the client from the factory cache; a closed client left there would be
        // handed out again on the next initialize() and fail every request.
        oAuthFactory.ungetOAuthService(getThing().getUID().getAsString());
    }

    @Override
    public void handleRemoval() {
        oAuthFactory.deleteServiceAndAccessToken(getThing().getUID().getAsString());
        super.handleRemoval();
    }
}
