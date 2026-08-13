package com.plsql2java.web.service;

import org.springframework.stereotype.Component;

import java.util.Arrays;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Stores JDBC credentials in memory for the duration of config resolution.
 * Passwords are stored as char[] and zeroed immediately after use. (SECURITY-03/12)
 */
@Component
public class CredentialStore {

    public record JdbcCredentials(String jdbcUrl, String username, char[] password) {}

    private final ConcurrentHashMap<String, JdbcCredentials> store = new ConcurrentHashMap<>();

    public void store(String configId, String jdbcUrl, String username, char[] password) {
        store.put(configId, new JdbcCredentials(jdbcUrl, username, password));
    }

    public JdbcCredentials retrieve(String configId) {
        return store.get(configId);
    }

    /** Zeroes the password array and removes it from the store. */
    public void clear(String configId) {
        JdbcCredentials creds = store.remove(configId);
        if (creds != null) {
            Arrays.fill(creds.password(), '\0');
        }
    }
}
