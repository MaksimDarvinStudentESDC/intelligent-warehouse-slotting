package com.warehouse.slotting.tracing;

import io.micrometer.common.KeyValues;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.server.observation.DefaultServerRequestObservationConvention;
import org.springframework.http.server.observation.ServerRequestObservationContext;
import org.springframework.http.server.observation.ServerRequestObservationConvention;

/** Keep HTTP route templates/status/method, not raw URLs or query strings, on server observations. */
@Configuration(proxyBeanMethods = false)
public class TracePrivacyConfig {
    @Bean
    ServerRequestObservationConvention warehouseHttpObservationConvention() {
        return new DefaultServerRequestObservationConvention() {
            @Override
            public KeyValues getHighCardinalityKeyValues(ServerRequestObservationContext context) {
                return KeyValues.empty();
            }
        };
    }
}
