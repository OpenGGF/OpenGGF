/**
 * Host-only restricted two-player controller networking for independently isolated sessions.
 *
 * <p>Security boundary:
 * <ul>
 *   <li>Only the trusted host instantiates and operates this package; isolated mod workers never
 *       receive references to hosts, clients, sockets, invitations, identities, or raw wire bytes.</li>
 *   <li>The wire protocol carries only host-sampled 11-bit logical controller button masks
 *       ({@link com.openggf.isolation.multiplayer.LogicalControllerMask}), keepalives, and
 *       shutdown notices. No arbitrary mod payloads, RPCs, paths, saves, or results exist.</li>
 *   <li>Sessions require an explicit out-of-band pre-paired invitation bound to a matching
 *       {@link com.openggf.isolation.multiplayer.ContentHash} and explicit host user consent,
 *       protected by mutual HMAC-SHA256 authentication, HKDF-SHA256 key derivation, and
 *       AES-256-GCM authenticated encryption, with optional host-supplied transport factories
 *       (such as pinned TLS).</li>
 *   <li>No client determinism or lockstep is assumed. Stale or disconnected remote input fails
 *       closed to {@link com.openggf.isolation.multiplayer.LogicalControllerMask#NEUTRAL}.</li>
 * </ul>
 */
package com.openggf.isolation.multiplayer;
