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

import java.time.Instant;

import org.eclipse.jdt.annotation.NonNullByDefault;
import org.eclipse.jdt.annotation.Nullable;
import org.openhab.core.config.discovery.AbstractDiscoveryService;
import org.openhab.core.config.discovery.DiscoveryResultBuilder;
import org.openhab.core.config.discovery.DiscoveryService;
import org.openhab.core.thing.ThingUID;
import org.openhab.core.thing.binding.ThingHandler;
import org.openhab.core.thing.binding.ThingHandlerService;
import org.osgi.service.component.annotations.Component;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;

/**
 * The {@link AirthingsCloudDiscoveryService} is responsible for descovering things of the AirthingAPI
 * 
 * @author Frieso Aeschbacher - Initial contribution
 */
@Component(service = DiscoveryService.class, immediate = true, configurationPid = "discovery.airthingscloud")
@NonNullByDefault
public class AirthingsCloudDiscoveryService extends AbstractDiscoveryService
        implements DiscoveryService, ThingHandlerService {

    private static final int SEARCH_TIME_SEC = 20;

    private final Logger logger = LoggerFactory.getLogger(AirthingsCloudDiscoveryService.class);

    private @Nullable AirthingsCloudConnectionHandler bridgeHandler;

    /**
     * Construct a {@link AirthingsCloudDiscoveryService}.
     * 
     * @author Frieso Aeschbacher - Initial contribution
     */
    public AirthingsCloudDiscoveryService() {
        super(AirthingsCloudBindingConstants.SUPPORTED_THING_TYPES_UIDS, SEARCH_TIME_SEC);
    }

    @Override
    public void setThingHandler(ThingHandler handler) {
        if (handler instanceof AirthingsCloudConnectionHandler) {
            bridgeHandler = (AirthingsCloudConnectionHandler) handler;
        }
    }

    @Override
    public @Nullable ThingHandler getThingHandler() {
        return bridgeHandler;
    }

    @Override
    protected void startScan() {
        logger.debug("Starting device scan.");
        AirthingsCloudConnectionHandler localBridge = bridgeHandler;
        if (localBridge != null) {
            JsonArray devices = localBridge.getDevices();
            if (devices != null) {
                for (JsonElement deviceElement : devices) {
                    if (deviceElement.isJsonObject()) {
                        JsonObject device = deviceElement.getAsJsonObject();
                        String id = device.get("id").getAsString();
                        logger.debug("Scan found device {}", id);
                        createResults(id, localBridge.getThing().getUID());
                    }
                }
            } else {
                logger.debug("Initialize, with empty devices");
                return;
            }
        } else {
            logger.debug("Initialize failed, bridge empty");
            return;
        }
    }

    private void createResults(String id, ThingUID bridgeUID) {
        ThingUID localAirThing = new ThingUID(AirthingsCloudBindingConstants.AIRTHINGSAPI_THING_TYPE, bridgeUID, id);
        thingDiscovered(DiscoveryResultBuilder.create(localAirThing).withLabel("Airthing device")
                .withProperty("deviceId", id).withBridge(bridgeUID).build());
        logger.debug("Finished device scan.");
    }

    @Override
    public void deactivate() {
        super.deactivate();
        var bridgeHandler = this.bridgeHandler;
        if (bridgeHandler != null) {
            removeOlderResults(Instant.now(), bridgeHandler.getThing().getUID());
        }
    }

    @Override
    protected synchronized void stopScan() {
        super.stopScan();
        var bridgeHandler = this.bridgeHandler;
        if (bridgeHandler != null) {
            removeOlderResults(getTimestampOfLastScan(), bridgeHandler.getThing().getUID());
        }
    }
}
