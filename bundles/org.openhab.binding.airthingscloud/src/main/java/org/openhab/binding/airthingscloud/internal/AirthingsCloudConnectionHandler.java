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

import java.io.IOException;
import java.lang.reflect.Field;
import java.time.Instant;
import java.util.Collection;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.Future;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.TimeUnit;

import org.eclipse.jdt.annotation.NonNullByDefault;
import org.eclipse.jdt.annotation.Nullable;
import org.eclipse.jetty.client.HttpClient;
import org.eclipse.jetty.client.api.ContentResponse;
import org.eclipse.jetty.client.api.Request;
import org.eclipse.jetty.http.HttpHeader;
import org.eclipse.jetty.http.HttpMethod;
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
import org.openhab.core.thing.ThingUID;
import org.openhab.core.thing.binding.BaseBridgeHandler;
import org.openhab.core.thing.binding.ThingHandler;
import org.openhab.core.thing.binding.ThingHandlerService;
import org.openhab.core.types.Command;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import com.google.gson.Gson;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;

/**
 * The {@link AirthingsCloudConnectionHandler} is responsible for handling the connection to the
 * Airthings API. It creates a secure connection and handles the token.
 *
 * @author Frieso Aeschbacher - Initial contribution
 */
@NonNullByDefault
public class AirthingsCloudConnectionHandler extends BaseBridgeHandler {

    private static final int REQUEST_TIMEOUT_SEC = 30;
    private static final int OAUTH_EXPIRE_BUFFER = 10;
    private static final int REINITIALIZATION_DELAY_SEC = 120;
    private static final String SCOPE = "read:device:current_values";

    private static final Object AUTHORIZATION_HEADER_MONITOR = new Object();
    private static @Nullable String lastAccessToken = null;
    private static final String BEARER = "Bearer ";

    private final Logger logger = LoggerFactory.getLogger(AirthingsCloudConnectionHandler.class);
    private String clientID;
    private String clientSecret;
    private int refreshInterval;
    private final OAuthFactory oAuthFactory;
    private @Nullable AccessTokenResponse oAuthResponse;
    private @Nullable OAuthClientService oAuthClientService;
    private String tokenURL;
    private String apiURL;
    private String authURL;
    private final HttpClient httpClient;

    private Map<String, ThingUID> registeredDevices;
    private @Nullable ScheduledFuture<?> pollingJob;
    private @Nullable Future<?> refreshJob;

    private @Nullable ScheduledFuture<?> reinitializationFuture;

    /**
     * Create a Bridge which connects to the Airthings API.
     * 
     * @param thing
     */
    public AirthingsCloudConnectionHandler(Bridge thing, OAuthFactory oAuthFactory, HttpClient httpClient) {
        super(thing);
        this.clientID = getConfigAs(AirthingsCloudConfiguration.class).client_id;
        this.clientSecret = getConfigAs(AirthingsCloudConfiguration.class).client_secret;
        this.tokenURL = getConfigAs(AirthingsCloudConfiguration.class).tokenURL;
        this.apiURL = getConfigAs(AirthingsCloudConfiguration.class).apiURL;
        this.refreshInterval = getConfigAs(AirthingsCloudConfiguration.class).refresh_interval;
        this.registeredDevices = new HashMap<String, ThingUID>();
        this.oAuthFactory = oAuthFactory;
        this.httpClient = httpClient;
        this.authURL = getConfigAs(AirthingsCloudConfiguration.class).authURL;
    }

    @Override
    public void initialize() {
        updateStatus(ThingStatus.UNKNOWN);
        logger.debug("Authenticating with: Thing: {}, TokenURL {}, ClientID {}, ClientSecret {}, AuthURL {}, Scope {}",
                this.getThing().getUID().getAsString(), tokenURL, this.clientID, this.clientSecret, authURL, SCOPE);
        oAuthClientService = oAuthFactory.createOAuthClientService(this.getThing().getUID().getAsString(), tokenURL,
                authURL, this.clientID, this.clientSecret, this.SCOPE, false);

        // .withGsonBuilder(new GsonBuilder());

        // new GsonBuilder().registerTypeAdapter(AccessTokenResponse.class, new AccessTokenResponseDeserializer()));

        scheduler.execute(() -> {
            if (!isAuthenticated()) {
                try {
                    authenticate();
                } catch (IOException e) {
                    if (logger.isInfoEnabled()) {
                        logger.info("Error in authenticating agains the airthings.com API {}", e.toString());
                    }
                    updateStatus(ThingStatus.OFFLINE);
                }
            }
            // read all Devices registered online and read its values
            if (isAuthenticated()) {
                updateStatus(ThingStatus.ONLINE);
                stopReinitializer();
                // poll every 10 Minutes per default or as set in config via UI.
                pollingJob = scheduler.scheduleWithFixedDelay(this::startAutomaticRefresh, 0, refreshInterval,
                        TimeUnit.SECONDS);
            } else {
                updateStatus(ThingStatus.OFFLINE);
            }
        });
    }

    /*
     * This method authenticates the bridge by getting a (new ) valid token
     */
    public void authenticate() throws IOException {
        if (logger.isDebugEnabled()) {
            logger.debug("Try to authenticate the Bridge");
        }
        OAuthClientService oAuthClientService = this.oAuthClientService;
        if (oAuthClientService == null) {
            logger.debug("ApiBridgeHandler is not ready, OAuthClientService not initialized");
            return;
        }
        if (!isAuthenticated()) {
            try {

                AccessTokenResponse accessTokenResponse = oAuthClientService.getAccessTokenByClientCredentials(SCOPE);
                if (accessTokenResponse == null) {
                    updateStatus(ThingStatus.OFFLINE, ThingStatusDetail.CONFIGURATION_PENDING,
                            "Configuration Pending....");
                    return;
                }
                // accessTokenResponse = oAuthClientService.getAccessTokenResponseByAuthorizationCode(null, null);
                // accessTokenResponse = oAuthClientService.refreshToken();
                this.oAuthResponse = accessTokenResponse;

                /*
                 * oAuthClient = new OAuthClient(new URLConnectionClient());
                 * 
                 * OAuthClientRequest request = OAuthClientRequest.tokenLocation(tokenURL)
                 * .setGrantType(GrantType.CLIENT_CREDENTIALS).setClientId(clientID).setClientSecret(clientSecret)
                 * .setScope("read:device:current_values").buildBodyMessage();
                 * 
                 * OAuthJSONAccessTokenResponse response = oAuthClient.accessToken(request, OAuth.HttpMethod.POST,
                 * OAuthJSONAccessTokenResponse.class);
                 */
                if (logger.isDebugEnabled()) {
                    logger.debug("Token expires in: {} seconds", oAuthResponse.getExpiresIn());
                }
            } catch (Exception exn) {
                logger.error("Authentication Error", exn);
                updateStatus(ThingStatus.OFFLINE);
                scheduleReinitialize();

            }
        }
    }

    /*
     * Verifies if the Token is still valid and therefore we have a valid connection.
     */

    public boolean isAuthenticated() {
        AccessTokenResponse localAuthResponse = oAuthResponse;
        if (localAuthResponse == null) {
            return false;
        } else {
            long expiresIn = localAuthResponse.getExpiresIn();

            if (logger.isDebugEnabled()) {
                logger.debug("isAuthenticated called, expiresIn = {}, createdOn {}, state {}", expiresIn,
                        localAuthResponse.getCreatedOn(), localAuthResponse.getState());
            }
            if (localAuthResponse.isExpired(Instant.now(), 100)) {
                refreshToken();
            }
            expiresIn = oAuthResponse.getExpiresIn();
            return expiresIn >= 1;
        }
    }

    /*
     * Returns the Status of this @AirthingsCloudConnectionHandler
     */
    public ThingStatus getStatus() {
        return getThing().getStatus();
    }

    /*
     * Returns a JsonArray with all Devices. Needed when scanning for new things.
     */
    public @Nullable JsonArray getDevices() {
        if (logger.isDebugEnabled()) {
            logger.debug("getDevices called");
        }
        /*
         * try {
         * authenticate();
         * } catch (IOException e) {
         * logger.error("Error in Authenticating at Airthings.com {}", e.toString());
         * }
         */
        if (isAuthenticated()) {
            // @NonNullByDefault
            // String accessToken = oAuthResponse.getAccessToken();
            try {
                // Create a GET-Request with an OAuth 2.0-Token

                Request request = createRequest(HttpMethod.GET, "");
                ContentResponse response = request.send();
                // HttpStatus.Code status = HttpStatus.getCode(response.getStatus());
                /*
                 * /
                 * 
                 * OAuthClientRequest apiRequest = new OAuthBearerClientRequest(apiURL).setAccessToken(accessToken)
                 * .buildQueryMessage();
                 * apiRequest.setHeader("Authorization", "Bearer " + accessToken);
                 * OAuthResourceResponse resp = localOAuthClient.resource(apiRequest, OAuth.HttpMethod.GET,
                 * OAuthResourceResponse.class);
                 * 
                 * // Process Response
                 * String responseBody = resp.getBody();
                 */
                Gson gson = new Gson();
                JsonObject coderollsJsonObject = gson.fromJson(response.getContentAsString(), JsonObject.class);
                JsonArray deviceJsonObject = coderollsJsonObject.getAsJsonArray("devices");

                // For debugging: list the complete result returned from airthings.com
                if (logger.isDebugEnabled()) {
                    for (JsonElement deviceElement : deviceJsonObject) {
                        if (deviceElement.isJsonObject()) {
                            JsonObject device = deviceElement.getAsJsonObject();
                            logger.debug("Device: {}", device);
                        }
                    }
                }
                return deviceJsonObject;
            } catch (Exception exn) {
                logger.error("Error in Reading", exn);
                updateStatus(ThingStatus.OFFLINE, ThingStatusDetail.COMMUNICATION_ERROR, exn.toString());
            }
        }
        return null;
    }

    /*
     * Register the thingUID with the coresponding ID of Airthings.com in a Map.
     */
    public void registerDevice(String id, ThingUID uid) {
        if (logger.isDebugEnabled()) {
            logger.debug("Registring Device id {} with thingUID {}", id, uid);
        }
        registeredDevices.put(id, uid);
    }

    /*
     * Uptdate a concrete device based upon it's ID of airthings.com
     */
    public AirththingsThingConfig update(String id) {
        // final ThingUID thingUID = registeredDevices.get(id);
        AirththingsThingConfig result = new AirththingsThingConfig();
        if (isAuthenticated()) {
            // String accessToken = oAuthResponse.getAccessToken();

            try {
                Request request = createRequest(HttpMethod.GET, "/" + id + "/latest-samples");
                ContentResponse response = request.send();
                // HttpStatus.Code status = HttpStatus.getCode(response.getStatus());
                /*
                 * URLConnectionClient ucc = new URLConnectionClient();
                 * apiRequest.setHeader("Authorization", "Bearer " + accessToken);
                 * oAuthClient = new org.apache.oltu.oauth2.client.OAuthClient(ucc);
                 * OAuthResourceResponse resp = oAuthClient.resource(apiRequest, OAuth.HttpMethod.GET,
                 * OAuthResourceResponse.class);
                 */
                if (logger.isDebugEnabled()) {
                    logger.debug("Response: {}", response.getContentAsString());
                }
                Gson gson = new Gson();
                JsonObject coderollsJsonObject = gson.fromJson(response.getContentAsString(), JsonObject.class);
                if (coderollsJsonObject != null) {
                    JsonObject deviceJsonArray = coderollsJsonObject.get("data").getAsJsonObject();

                    for (Map.Entry<String, JsonElement> entry : deviceJsonArray.entrySet()) {
                        String fieldName = entry.getKey();
                        JsonElement fieldValue = entry.getValue();

                        if (fieldValue.isJsonPrimitive() && !fieldValue.isJsonNull()) {
                            // Prüfe, ob es sich um eine Number handelt
                            if (fieldValue.getAsJsonPrimitive().isNumber()) {
                                Number value = fieldValue.getAsNumber();
                                setField(result, fieldName, value);
                            }
                        }
                    }
                }

            } catch (Exception exn) {
                logger.info("Error in Reading values of device with id {}. Got Exception {}", id, exn.toString());
                updateStatus(ThingStatus.OFFLINE, ThingStatusDetail.COMMUNICATION_ERROR, exn.toString());
            }
        }
        return result;
    }

    // Hilfsmethode, um das Feld im Objekt dynamisch zu setzen
    private void setField(AirththingsThingConfig config, String fieldName, Number value) {
        try {
            Field field = config.getClass().getDeclaredField(fieldName);
            field.set(config, value);
        } catch (NoSuchFieldException | IllegalAccessException e) {
            // Fehlerbehandlung, falls das Feld nicht gefunden oder nicht gesetzt werden kann
        }
    }

    /**
     * Finds and returns a child thing for a given UID of this bridge.
     *
     * @param uid uid of the child thing
     * @return child thing with the given uid or null if thing was not found
     */
    public @Nullable Thing getThingByUID(ThingUID uid) {
        Bridge bridge = getThing();
        List<Thing> things = bridge.getThings();
        for (Thing thing : things) {
            if (thing.getUID().equals(uid)) {
                return thing;
            }
        }
        return null;
    }

    /*
     * Refresh the values of the registered devices periodically
     */
    private void startAutomaticRefresh() {
        Runnable runnable = () -> {
            for (var device : registeredDevices.entrySet()) {
                if (logger.isDebugEnabled()) {
                    logger.debug("Update called for ID: {}", device.getKey());
                }
                ThingHandler thing = getThingByUID(device.getValue()).getHandler();
                if (thing instanceof AirthingsCloudThingsHandler) {
                    ((AirthingsCloudThingsHandler) thing).updateAndPublishData();
                }
            }
        };
        refreshJob = scheduler.submit(runnable);
    }

    /*
     * Close all open Schedulers and connections to Airthingsapi.
     */
    @Override
    public void dispose() {
        logger.debug("ConnectionHandler connection closed, disposing");

        Future<?> localRefreshJob = refreshJob;
        if (localRefreshJob != null) {
            localRefreshJob.cancel(true);
        }
        ScheduledFuture<?> localPollingJob = pollingJob;
        if (localPollingJob != null) {
            localPollingJob.cancel(true);
            localPollingJob = null;
        }
        OAuthClientService localOAuthClientService = oAuthClientService;
        if (localOAuthClientService != null) {
            localOAuthClientService.close();
        }
    }

    /*
     * Must be overwritten, nothing to do.
     */
    @Override
    public void handleCommand(ChannelUID channelUID, Command command) {
        if (logger.isDebugEnabled()) {
            logger.debug("Handle Command: {} command {}", channelUID.toString(), command.toString());
        }
    }

    /*
     * As the discoveryservice needs this bridge to find the things, we need to implement
     * this method.
     */
    @Override
    public Collection<Class<? extends ThingHandlerService>> getServices() {
        return Collections.singleton(AirthingsCloudDiscoveryService.class);
    }

    /*
     * Refresh the token if needed
     */
    private synchronized void refreshToken() {
        try {
            logger.debug("Refresh Token called");
            // refresh token, destroy local Token
            oAuthResponse = null;
            oAuthResponse = oAuthClientService.refreshToken();
        } catch (Exception e) {
            logger.error("Error in refreshing Token of Airthings.com {}", e.toString());

        }
    }

    @NonNullByDefault
    private Request createRequest(HttpMethod method, String path)
            throws IOException, OAuthException, OAuthResponseException {
        OAuthClientService oAuthClientService = this.oAuthClientService;
        logger.debug("create Request called with method {} path {}", method, path);
        if (oAuthClientService == null & !isAuthenticated()) {
            throw new OAuthException("No valid oAuthClientService defined");
        }
        String authorizationHeader = BEARER + oAuthResponse.getAccessToken();
        return httpClient.newRequest(apiURL + path).header(HttpHeader.AUTHORIZATION, authorizationHeader).method(method)
                .timeout(REQUEST_TIMEOUT_SEC, TimeUnit.SECONDS);
    }

    private synchronized void scheduleReinitialize() {
        @Nullable
        ScheduledFuture<?> reinitializationFuture = this.reinitializationFuture;
        if (reinitializationFuture != null && !reinitializationFuture.isDone()) {
            logger.debug("Reinitialization is already scheduled. Starting in {} seconds. bridge={}",
                    reinitializationFuture.getDelay(TimeUnit.SECONDS), getThing().getLabel());
        } else {
            this.reinitializationFuture = scheduler.schedule(() -> {
                logger.debug("Reinitalize called");
                initialize();
            }, AirthingsCloudConnectionHandler.REINITIALIZATION_DELAY_SEC, TimeUnit.SECONDS);
        }
    }

    private synchronized void stopReinitializer() {
        @Nullable
        ScheduledFuture<?> reinitializationFuture = this.reinitializationFuture;
        if (reinitializationFuture != null) {
            reinitializationFuture.cancel(true);
            this.reinitializationFuture = null;
        }
    }
}
