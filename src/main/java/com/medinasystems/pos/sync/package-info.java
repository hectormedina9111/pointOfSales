/**
 * Sync: store registration and connection, store credentials, and the id ranges of each store.
 * A store sends a connection request to the central node; the administrator approves it, and the store collects its
 * identity and credentials and adjusts its sequences to its own range. Data replication comes later.
 */
@ApplicationModule(displayName = "Sync")
package com.medinasystems.pos.sync;

import org.springframework.modulith.ApplicationModule;
