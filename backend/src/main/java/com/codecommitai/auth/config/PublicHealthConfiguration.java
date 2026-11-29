package com.codecommitai.auth.config;

import org.springframework.beans.factory.ObjectProvider;
import org.springframework.boot.actuate.endpoint.ApiVersion;
import org.springframework.boot.actuate.endpoint.web.annotation.EndpointWebExtension;
import org.springframework.boot.health.actuate.endpoint.HealthDescriptor;
import org.springframework.boot.health.actuate.endpoint.HealthEndpoint;
import org.springframework.boot.health.actuate.endpoint.HealthEndpointGroups;
import org.springframework.boot.health.actuate.endpoint.HealthEndpointWebExtension;
import org.springframework.boot.health.actuate.endpoint.StatusAggregator;
import org.springframework.boot.health.autoconfigure.actuate.endpoint.HealthEndpointProperties;
import org.springframework.boot.health.registry.HealthContributorRegistry;
import org.springframework.boot.health.registry.ReactiveHealthContributorRegistry;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.time.Duration;
import java.util.Map;
import java.util.Set;

@Configuration(proxyBeanMethods = false)
public class PublicHealthConfiguration {

    @Bean
    HealthEndpointWebExtension healthEndpointWebExtension(HealthContributorRegistry contributors,
            ObjectProvider<ReactiveHealthContributorRegistry> reactiveContributors, HealthEndpointGroups groups,
            HealthEndpointProperties properties) {
        return new StatusOnlyHealthExtension(contributors, reactiveContributors.getIfAvailable(), groups,
                properties.getLogging().getSlowIndicatorThreshold());
    }

    @EndpointWebExtension(endpoint = HealthEndpoint.class)
    static final class StatusOnlyHealthExtension extends HealthEndpointWebExtension {

        StatusOnlyHealthExtension(HealthContributorRegistry contributors,
                ReactiveHealthContributorRegistry reactiveContributors, HealthEndpointGroups groups, Duration threshold) {
            super(contributors, reactiveContributors, groups, threshold);
        }

        @Override
        protected HealthDescriptor aggregateDescriptors(ApiVersion apiVersion, Map<String, HealthDescriptor> contributions,
                StatusAggregator aggregator, boolean showComponents, Set<String> groupNames) {
            return super.aggregateDescriptors(apiVersion, contributions, aggregator, false, null);
        }
    }
}
