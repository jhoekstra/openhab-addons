/**
 * Copyright (c) 2010-2023 Contributors to the openHAB project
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

import java.util.Optional;

import org.eclipse.jdt.annotation.NonNullByDefault;
import org.eclipse.jdt.annotation.Nullable;
import org.openhab.core.library.types.QuantityType;
import org.openhab.core.thing.Bridge;
import org.openhab.core.thing.ChannelUID;
import org.openhab.core.thing.Thing;
import org.openhab.core.thing.ThingStatus;
import org.openhab.core.thing.ThingStatusDetail;
import org.openhab.core.thing.binding.BaseThingHandler;
import org.openhab.core.thing.binding.ThingHandler;
import org.openhab.core.types.Command;
import org.openhab.core.types.RefreshType;
import org.openhab.core.types.State;
import org.openhab.core.types.UnDefType;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * The {@link AirthingsCloudThingsHandler} is responsible§ for representing a Device on Airthings
 * 
 * @author Frieso Aeschbacher - Initial contribution
 */

@NonNullByDefault
public class AirthingsCloudThingsHandler extends BaseThingHandler {

    private Logger logger = LoggerFactory.getLogger(AirthingsCloudThingsHandler.class);
    private @Nullable AirthingsCloudConnectionHandler airthingsConnectionHanlder;
    private String id = "";
    private AirththingsThingConfig config;

    public AirthingsCloudThingsHandler(Thing thing) {
        super(thing);
        config = this.getConfigAs(AirththingsThingConfig.class);
        id = config.deviceId;
    }

    @Override
    public void handleCommand(ChannelUID channelUID, Command command) {
        logger.debug("AirthingThing got command: {} and ChannelUID: {} ", command.toFullString(),
                channelUID.getIdWithoutGroup());
        if (command instanceof RefreshType) {
            updateAndPublishData();
            return;
        }
    }

    @Override
    public void initialize() {
        this.id = getConfig().as(AirththingsThingConfig.class).deviceId;
        if (logger.isDebugEnabled()) {
            logger.debug("Initialize of AirthingsCloudThingsHandler called. DeviceID = {}", this.id);
        }
        this.airthingsConnectionHanlder = getBridgeHandler();
        this.config = getThing().getConfiguration().as(AirththingsThingConfig.class);

        if (airthingsConnectionHanlder != null) {
            airthingsConnectionHanlder.registerDevice(this.id, getThing().getUID());
            try {
                ThingStatus bridgeStatus = airthingsConnectionHanlder.getStatus();
                if (bridgeStatus == ThingStatus.ONLINE && getThing().getStatus() != ThingStatus.ONLINE) {
                    updateStatus(ThingStatus.ONLINE, ThingStatusDetail.NONE);
                } else if (bridgeStatus == ThingStatus.OFFLINE) {
                    updateStatus(ThingStatus.OFFLINE, ThingStatusDetail.BRIDGE_OFFLINE);
                }
            } catch (Exception e) {
                logger.info("Could not update ThingStatus ", e);
                updateStatus(ThingStatus.OFFLINE, ThingStatusDetail.BRIDGE_OFFLINE, e.toString());
            }
        }
    }

    /*
     * Update all Channels with new values
     */
    public void updateAndPublishData() {

        getAirQualityData().ifPresent(data -> {
            getThing().getChannels().stream().filter(channel -> isLinked(channel.getUID().getId())).forEach(channel -> {
                State state;
                ChannelUID channelUID = channel.getUID();
                state = getValue(channelUID.getIdWithoutGroup(), channelUID.getGroupId(), data);
                if (logger.isDebugEnabled()) {
                    logger.debug("Channel: {} updated with value {}", channelUID, state);
                }
                updateState(channelUID, state);
            });
        });
    }

    /**
     * Request new air quality data from Airhtings service
     *
     * @return an optional air quality data object mapping the JSON response
     */
    private Optional<AirththingsThingConfig> getAirQualityData() {
        logger.debug("getAirQualityData called");
        AirththingsThingConfig result = null;
        AirthingsCloudConnectionHandler localConnectionHandler = airthingsConnectionHanlder;
        if (localConnectionHandler != null) {
            try {
                if (!localConnectionHandler.isAuthenticated()) {
                    localConnectionHandler.authenticate();
                }
                result = localConnectionHandler.update(this.id);
                updateStatus(ThingStatus.ONLINE);
            } catch (Exception e) {
                updateStatus(ThingStatus.OFFLINE, ThingStatusDetail.OFFLINE.COMMUNICATION_ERROR, e.getMessage());
            }
        }
        return Optional.ofNullable(result);
    }

    /*
     * Gets the ID of this Thing
     */
    public String getID() {
        return this.id;
    }

    /*
     * Gets the Value for a channel from the response of Airhtings and updates the channel
     */
    private State getValue(String channelId, @Nullable String groupId, AirththingsThingConfig data) {
        if (logger.isDebugEnabled()) {
            logger.debug("getValue() called for channel: {}", channelId);
        }
        switch (channelId) {
            case CHANNEL_ID_BATTERY:
                Number battery = data.battery;
                return battery != null ? new QuantityType<>(battery, PERCENT) : UnDefType.NULL;

            case CHANNEL_ID_CO2:
                Number co2 = data.co2;
                return co2 != null ? new QuantityType<>(co2, PARTS_PER_MILLION) : UnDefType.NULL;

            case CHANNEL_ID_HUMIDITY:
                Number hum = data.humidity;
                return hum != null ? new QuantityType<>(hum, PERCENT) : UnDefType.NULL;

            case CHANNEL_ID_TEMPERATURE:
                Number temperature = data.temp;
                return temperature != null ? new QuantityType<>(temperature, CELSIUS) : UnDefType.NULL;

            case CHANNEL_ID_PRESSURE:
                Number pressure = data.pressure;
                return pressure != null ? new QuantityType<>(pressure, MILLIBAR) : UnDefType.NULL;

            case CHANNEL_ID_TVOC:
                Number tvoc = data.voc;
                return tvoc != null ? new QuantityType<>(tvoc, PARTS_PER_BILLION) : UnDefType.NULL;

            case CHANNEL_ID_RADON_ST_AVG:
                Number rad = data.radonShortTermAvg;
                return rad != null ? new QuantityType<>(rad, BECQUEREL_PER_CUBIC_METRE) : UnDefType.NULL;

            case CHANNEL_ID_RADON_LT_AVG:
                Number rad2 = data.radonLongTermAvg;
                return rad2 != null ? new QuantityType<>(rad2, BECQUEREL_PER_CUBIC_METRE) : UnDefType.NULL;

            case CHANNEL_ID_PM1:
                Number pm1 = data.pm1;
                return pm1 != null ? new QuantityType<>(pm1, MICROGRAM_PER_CUBICMETRE) : UnDefType.NULL;

            case CHANNEL_ID_PM25:
                Number pm25 = data.pm25;
                // Units.MICROGRAM_PER_CUBICMETRE
                return pm25 != null ? new QuantityType<>(pm25, MICROGRAM_PER_CUBICMETRE) : UnDefType.NULL;

            default:
                return UnDefType.NULL;
        }
    }

    @Nullable
    private synchronized AirthingsCloudConnectionHandler getBridgeHandler() {
        Bridge bridge = getBridge();
        if (bridge == null) {
            logger.info("Required bridge not defined for device {}.", getThing().getUID());
            return null;
        } else {
            return getBridgeHandler(bridge);
        }
    }

    /**
     * Returns the Bridge of this Thing.
     */
    @Nullable
    private synchronized AirthingsCloudConnectionHandler getBridgeHandler(Bridge bridge) {
        AirthingsCloudConnectionHandler bridgeHandler = null;

        ThingHandler handler = bridge.getHandler();
        if (handler instanceof AirthingsCloudConnectionHandler) {
            bridgeHandler = (AirthingsCloudConnectionHandler) handler;
        } else {
            logger.info("No available bridge handler found yet. Bridge: {} .", bridge.getUID());
            bridgeHandler = null;
        }
        return bridgeHandler;
    }
}
