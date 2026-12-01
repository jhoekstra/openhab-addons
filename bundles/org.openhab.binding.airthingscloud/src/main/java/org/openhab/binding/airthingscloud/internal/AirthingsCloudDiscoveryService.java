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

import java.util.Set;

import org.eclipse.jdt.annotation.NonNullByDefault;
import org.eclipse.jdt.annotation.Nullable;
import org.openhab.core.config.discovery.AbstractThingHandlerDiscoveryService;
import org.openhab.core.config.discovery.DiscoveryResultBuilder;
import org.openhab.core.thing.ThingUID;
import org.osgi.service.component.annotations.Component;
import org.osgi.service.component.annotations.ServiceScope;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;

/**
 * The {@link AirthingsCloudDiscoveryService} discovers the devices registered with the Airthings account
 * of a bridge.
 *
 * @author Frieso Aeschbacher - Initial contribution
 */
@Component(scope = ServiceScope.PROTOTYPE, service = AirthingsCloudDiscoveryService.class)
@NonNullByDefault
public class AirthingsCloudDiscoveryService
        extends AbstractThingHandlerDiscoveryService<AirthingsCloudConnectionHandler> {

    private static final int SEARCH_TIME_SEC = 20;

    private final Logger logger = LoggerFactory.getLogger(AirthingsCloudDiscoveryService.class);

    public AirthingsCloudDiscoveryService() {
        super(AirthingsCloudConnectionHandler.class, Set.of(AIRTHINGSAPI_THING_TYPE), SEARCH_TIME_SEC, false);
    }

    @Override
    protected void startScan() {
        ThingUID bridgeUID = thingHandler.getThing().getUID();
        try {
            for (JsonObject device : thingHandler.getDevices()) {
                String id = getString(device, "id");
                if (id == null || id.isBlank()) {
                    continue;
                }
                String type = getString(device, "deviceType");
                JsonElement segment = device.get("segment");
                String name = segment instanceof JsonObject segmentObject ? getString(segmentObject, "name") : null;
                String label = "Airthings " + (type != null ? type + " " : "") + (name != null ? name : id);
                logger.debug("Scan found device {} ({})", id, label);
                ThingUID thingUID = new ThingUID(AIRTHINGSAPI_THING_TYPE, bridgeUID, id);
                thingDiscovered(
                        DiscoveryResultBuilder.create(thingUID).withLabel(label).withProperty(PROPERTY_DEVICE_ID, id)
                                .withRepresentationProperty(PROPERTY_DEVICE_ID).withBridge(bridgeUID).build());
            }
        } catch (AirthingsCloudException e) {
            logger.debug("Device scan failed: {}", e.getMessage());
        }
    }

    @Override
    protected synchronized void stopScan() {
        super.stopScan();
        removeOlderResults(getTimestampOfLastScan(), thingHandler.getThing().getUID());
    }

    private static @Nullable String getString(JsonObject object, String member) {
        JsonElement element = object.get(member);
        return element != null && element.isJsonPrimitive() ? element.getAsString() : null;
    }
}
