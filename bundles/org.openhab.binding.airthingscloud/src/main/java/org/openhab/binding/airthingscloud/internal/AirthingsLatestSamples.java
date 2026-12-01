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

import org.eclipse.jdt.annotation.NonNullByDefault;
import org.eclipse.jdt.annotation.Nullable;

/**
 * The {@link AirthingsLatestSamples} maps the "data" object of the Airthings
 * <code>/devices/{id}/latest-samples</code> response. Values a device does not measure stay null.
 *
 * @author Frieso Aeschbacher - Initial contribution
 */
@NonNullByDefault
public class AirthingsLatestSamples {
    public @Nullable Double battery;
    public @Nullable Double co2;
    public @Nullable Double humidity;
    public @Nullable Double pm1;
    public @Nullable Double pm25;
    public @Nullable Double pressure;
    public @Nullable Double radonShortTermAvg;
    public @Nullable Double radonLongTermAvg;
    public @Nullable Double temp;
    public @Nullable Double voc;
}
