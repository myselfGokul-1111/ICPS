package com.mycompany.icps;

import com.mongodb.client.MongoClient;
import com.mongodb.client.MongoClients;
import com.mongodb.client.MongoDatabase;

/**
 * Singleton MongoDB connection.
 * FIX: Original code created a new MongoClient on every getDatabase() call,
 * causing connection leaks. Now reuses one shared client.
 */
public class MongoDBConnection {
    private static final String URI = "mongodb://localhost:27017";
    private static MongoClient client;

    public static MongoDatabase getDatabase() {
        if (client == null) {
            client = MongoClients.create(URI);
        }
        return client.getDatabase("InsuranceDB");
    }

    public static void close() {
        if (client != null) {
            client.close();
            client = null;
        }
    }
}
