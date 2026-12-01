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

/**
 * The {@link AirththingsThingConfig} class contains fields mapping thing configuration parameters.
 *
 * @author Frieso Aeschbacher - Initial contribution
 */
public class AirththingsThingConfig {

    public String deviceId = "";

    public String deviceType = "";

    public String productName = "";

    public Number battery = null;

    public Number co2 = null;

    public Number humidity = null;

    public Number pm1 = null;

    public Number pm25 = null;

    public Number pressure = null;

    public Number radonShortTermAvg = null;

    public Number radonLongTermAvg = null;

    public Number temp = null;

    public Number voc = null;
}
