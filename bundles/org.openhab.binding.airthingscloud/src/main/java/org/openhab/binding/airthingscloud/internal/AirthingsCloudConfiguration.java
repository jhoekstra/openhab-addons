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

import org.eclipse.jdt.annotation.NonNullByDefault;

/**
 * The {@link AirthingsCloudConfiguration} class contains fields mapping thing configuration parameters.
 *
 * @author Frieso Aeschbacher - Initial contribution
 */
@NonNullByDefault
public class AirthingsCloudConfiguration {

    /**
     * Configuration parameters. Client_id and client_secret are passed over via configuration.
     */
    public final String tokenURL = "https://accounts-api.airthings.com/v1/token";
    public final String apiURL = "https://ext-api.airthings.com/v1/devices";
    public final String authURL = "https://accounts.airthings.com/authorize";
    public String client_id = "";
    public String client_secret = "";
    public final String scope = "read:device:current_values";
    // Set Default to 10 Minutes for refresh
    public int refresh_interval = 600;
}
