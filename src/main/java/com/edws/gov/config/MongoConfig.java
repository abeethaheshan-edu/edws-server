package com.edws.gov.config;

import org.springframework.boot.mongodb.autoconfigure.MongoClientSettingsBuilderCustomizer;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.data.mongodb.MongoDatabaseFactory;
import org.springframework.data.mongodb.MongoTransactionManager;
import org.springframework.data.mongodb.config.EnableMongoAuditing;

import java.util.concurrent.TimeUnit;


@Configuration
@EnableMongoAuditing
public class MongoConfig {

    @Bean
    MongoTransactionManager mongoTransactionManager(MongoDatabaseFactory factory) {
        return new MongoTransactionManager(factory);
    }

    @Bean
    MongoClientSettingsBuilderCustomizer resilientMongoClientSettings() {
        return builder -> builder
                .retryReads(true)
                .retryWrites(true)
                .applyToConnectionPoolSettings(pool -> pool
                        .minSize(0)
                        .maxSize(50)
                        .maxConnectionIdleTime(60, TimeUnit.SECONDS)
                        .maxConnectionLifeTime(30, TimeUnit.MINUTES))
                .applyToSocketSettings(socket -> socket
                        .connectTimeout(20, TimeUnit.SECONDS))
                .applyToClusterSettings(cluster -> cluster
                        .serverSelectionTimeout(30, TimeUnit.SECONDS))
                .applyToServerSettings(server -> server
                        .heartbeatFrequency(10, TimeUnit.SECONDS));
    }
}
