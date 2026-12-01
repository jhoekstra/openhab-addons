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
import static org.openhab.core.library.unit.SIUnits.CELSIUS;
import static org.openhab.core.library.unit.Units.BECQUEREL_PER_CUBIC_METRE;
import static org.openhab.core.library.unit.Units.MICROGRAM_PER_CUBICMETRE;
import static org.openhab.core.library.unit.Units.MILLIBAR;
import static org.openhab.core.library.unit.Units.PARTS_PER_BILLION;
import static org.openhab.core.library.unit.Units.PARTS_PER_MILLION;
import static org.openhab.core.library.unit.Units.PERCENT;

import javax.measure.Unit;

import org.eclipse.jdt.annotation.NonNullByDefault;
import org.eclipse.jdt.annotation.Nullable;
import org.openhab.core.library.types.QuantityType;
import org.openhab.core.thing.Bridge;
import org.openhab.core.thing.Channel;
import org.openhab.core.thing.ChannelUID;
import org.openhab.core.thing.Thing;
import org.openhab.core.thing.ThingStatus;
import org.openhab.core.thing.ThingStatusDetail;
import org.openhab.core.thing.ThingStatusInfo;
import org.openhab.core.thing.binding.BaseThingHandler;
import org.openhab.core.types.Command;
import org.openhab.core.types.RefreshType;
import org.openhab.core.types.State;
import org.openhab.core.types.UnDefType;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * The {@link AirthingsCloudThingsHandler} is responsible for representing a Device on Airthings
 *
 * @author Frieso Aeschbacher - Initial contribution
 */
@NonNullByDefault
public class AirthingsCloudThingsHandler extends BaseThingHandler {

    private final Logger logger = LoggerFactory.getLogger(AirthingsCloudThingsHandler.class);
    private String deviceId = "";
    private @Nullable AirthingsLatestSamples lastSamples;

    public AirthingsCloudThingsHandler(Thing thing) {
        super(thing);
    }

    @Override
    public void initialize() {
        deviceId = getConfigAs(AirthingsDeviceConfiguration.class).deviceId;
        lastSamples = null;
        if (deviceId.isBlank()) {
            updateStatus(ThingStatus.OFFLINE, ThingStatusDetail.CONFIGURATION_ERROR, "Device ID is not configured");
            return;
        }
        Bridge bridge = getBridge();
        if (bridge == null) {
            updateStatus(ThingStatus.OFFLINE, ThingStatusDetail.CONFIGURATION_ERROR, "No bridge configured");
        } else if (bridge.getStatus() != ThingStatus.ONLINE) {
            updateStatus(ThingStatus.OFFLINE, ThingStatusDetail.BRIDGE_OFFLINE);
        } else {
            updateStatus(ThingStatus.UNKNOWN);
            scheduler.execute(this::refresh);
        }
    }

    @Override
    public void bridgeStatusChanged(ThingStatusInfo bridgeStatusInfo) {
        if (bridgeStatusInfo.getStatus() == ThingStatus.ONLINE) {
            updateStatus(ThingStatus.UNKNOWN);
            scheduler.execute(this::refresh);
        } else {
            updateStatus(ThingStatus.OFFLINE, ThingStatusDetail.BRIDGE_OFFLINE);
        }
    }

    /*
     * REFRESH is answered from the last fetched values. Fetching per REFRESH would cost one API call
     * per linked channel, and the Airthings API is rate limited.
     */
    @Override
    public void handleCommand(ChannelUID channelUID, Command command) {
        if (command instanceof RefreshType) {
            AirthingsLatestSamples samples = lastSamples;
            if (samples != null) {
                updateState(channelUID, getValue(channelUID.getIdWithoutGroup(), samples));
            }
        }
    }

    /**
     * Fetches the latest samples from the Airthings API and updates all linked channels.
     * Called on initialization and periodically by the bridge.
     */
    public synchronized void refresh() {
        Bridge bridge = getBridge();
        if (bridge == null || !(bridge.getHandler() instanceof AirthingsCloudConnectionHandler bridgeHandler)) {
            updateStatus(ThingStatus.OFFLINE, ThingStatusDetail.BRIDGE_UNINITIALIZED);
            return;
        }
        if (bridge.getStatus() != ThingStatus.ONLINE) {
            return;
        }
        try {
            AirthingsLatestSamples samples = bridgeHandler.getLatestSamples(deviceId);
            lastSamples = samples;
            updateStatus(ThingStatus.ONLINE);
            for (Channel channel : getThing().getChannels()) {
                ChannelUID channelUID = channel.getUID();
                if (isLinked(channelUID)) {
                    State state = getValue(channelUID.getIdWithoutGroup(), samples);
                    logger.debug("Channel {} updated with value {}", channelUID, state);
                    updateState(channelUID, state);
                }
            }
        } catch (AirthingsCloudException e) {
            logger.debug("Reading device {} failed: {}", deviceId, e.getMessage());
            updateStatus(ThingStatus.OFFLINE, ThingStatusDetail.COMMUNICATION_ERROR, e.getMessage());
        }
    }

    private State getValue(String channelId, AirthingsLatestSamples data) {
        return switch (channelId) {
            case CHANNEL_ID_BATTERY -> toState(data.battery, PERCENT);
            case CHANNEL_ID_CO2 -> toState(data.co2, PARTS_PER_MILLION);
            case CHANNEL_ID_HUMIDITY -> toState(data.humidity, PERCENT);
            case CHANNEL_ID_TEMPERATURE -> toState(data.temp, CELSIUS);
            case CHANNEL_ID_PRESSURE -> toState(data.pressure, MILLIBAR);
            case CHANNEL_ID_TVOC -> toState(data.voc, PARTS_PER_BILLION);
            case CHANNEL_ID_RADON_ST_AVG -> toState(data.radonShortTermAvg, BECQUEREL_PER_CUBIC_METRE);
            case CHANNEL_ID_RADON_LT_AVG -> toState(data.radonLongTermAvg, BECQUEREL_PER_CUBIC_METRE);
            case CHANNEL_ID_PM1 -> toState(data.pm1, MICROGRAM_PER_CUBICMETRE);
            case CHANNEL_ID_PM25 -> toState(data.pm25, MICROGRAM_PER_CUBICMETRE);
            default -> UnDefType.NULL;
        };
    }

    private static State toState(@Nullable Double value, Unit<?> unit) {
        return value != null ? new QuantityType<>(value, unit) : UnDefType.NULL;
    }
}
