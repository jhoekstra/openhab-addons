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

import org.eclipse.jdt.annotation.NonNullByDefault;
import org.eclipse.jdt.annotation.Nullable;
import org.eclipse.jetty.client.HttpClient;
import org.openhab.core.auth.client.oauth2.OAuthFactory;
import org.openhab.core.io.net.http.HttpClientFactory;
import org.openhab.core.thing.Bridge;
import org.openhab.core.thing.Thing;
import org.openhab.core.thing.ThingTypeUID;
import org.openhab.core.thing.binding.BaseThingHandlerFactory;
import org.openhab.core.thing.binding.ThingHandler;
import org.openhab.core.thing.binding.ThingHandlerFactory;
import org.osgi.service.component.annotations.Activate;
import org.osgi.service.component.annotations.Component;
import org.osgi.service.component.annotations.Reference;
import org.osgi.service.http.HttpService;

/**
 * The {@link AirthingsCloudHandlerFactory} is responsible for creating things and thing
 * handlers.
 *
 * @author Frieso Aeschbacher - Initial contribution
 */
@NonNullByDefault
@Component(configurationPid = "binding. ", service = ThingHandlerFactory.class)
public class AirthingsCloudHandlerFactory extends BaseThingHandlerFactory {

    private final HttpClient httpClient;
    private final OAuthFactory oAuthFactory;

    @Activate
    public AirthingsCloudHandlerFactory(final @Reference HttpClientFactory factory,
            final @Reference HttpService httpService, final @Reference OAuthFactory oAuthFactory) {
        this.httpClient = factory.getCommonHttpClient();
        this.oAuthFactory = oAuthFactory;
    }

    @Override
    public boolean supportsThingType(ThingTypeUID thingTypeUID) {
        return AirthingsCloudBindingConstants.SUPPORTED_THING_TYPES_UIDS.contains(thingTypeUID);
    }

    @Override
    protected @Nullable ThingHandler createHandler(Thing thing) {
        ThingTypeUID thingTypeUID = thing.getThingTypeUID();
        if (thingTypeUID.equals(AIRTHINGSAPI_BRIDGE_TYPE)) {
            if (thing instanceof Bridge) {
                return new AirthingsCloudConnectionHandler((Bridge) thing, oAuthFactory, httpClient);
            } else {
                return null;
            }

        } else if (thingTypeUID.equals(AIRTHINGSAPI_THING_TYPE)) {
            return new AirthingsCloudThingsHandler(thing);
        }
        return null;
    }
}
