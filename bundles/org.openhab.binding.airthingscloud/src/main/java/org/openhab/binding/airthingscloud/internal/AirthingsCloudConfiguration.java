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

/**
 * The {@link AirthingsCloudConfiguration} class contains fields mapping the bridge configuration parameters.
 * The field names match the configuration keys of existing bridges and must not be renamed.
 *
 * @author Frieso Aeschbacher - Initial contribution
 */
@NonNullByDefault
public class AirthingsCloudConfiguration {
    public String client_id = "";
    public String client_secret = "";
    /** Polling interval in seconds, 10 minutes by default. */
    public int refresh_interval = 600;
}
