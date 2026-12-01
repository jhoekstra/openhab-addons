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

import java.util.Set;

import org.eclipse.jdt.annotation.NonNullByDefault;
import org.openhab.core.thing.ThingTypeUID;

/**
 * The {@link AirthingsCloudBindingConstants} class defines common constants, which are
 * used across the whole binding.
 *
 * @author Frieso Aeschbacher - Initial contribution
 */
@NonNullByDefault
public class AirthingsCloudBindingConstants {

    private static final String BINDING_ID = "airthingscloud";

    // List of all Thing Type UIDs
    public static final ThingTypeUID AIRTHINGSAPI_BRIDGE_TYPE = new ThingTypeUID(BINDING_ID,
            "AirthingsCloudConnectionHandler");
    public static final ThingTypeUID AIRTHINGSAPI_THING_TYPE = new ThingTypeUID(BINDING_ID, "airthings_thing");
    public static final Set<ThingTypeUID> SUPPORTED_THING_TYPES_UIDS = Set.of(AIRTHINGSAPI_BRIDGE_TYPE,
            AIRTHINGSAPI_THING_TYPE);

    // Channel IDs
    public static final String CHANNEL_ID_HUMIDITY = "humidity";
    public static final String CHANNEL_ID_TEMPERATURE = "temp";
    public static final String CHANNEL_ID_PRESSURE = "pressure";
    public static final String CHANNEL_ID_CO2 = "co2";
    public static final String CHANNEL_ID_TVOC = "voc";
    public static final String CHANNEL_ID_RADON_ST_AVG = "radonShortTermAvg";
    public static final String CHANNEL_ID_RADON_LT_AVG = "radonLongTermAvg";
    public static final String CHANNEL_ID_BATTERY = "battery";
    public static final String CHANNEL_ID_PM1 = "pm1";
    public static final String CHANNEL_ID_PM25 = "pm25";
}
