package mt.pack.util;

import java.security.SecureRandom;
import java.util.Iterator;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Управляет временными токенами скачивания (/dl/<token>), привязанными к IP и TTL.
 */
public final class TokenManager {

    private static final SecureRandom RANDOM = new SecureRandom();
    private static final char[] ALPHABET = "abcdefghijklmnopqrstuvwxyzABCDEFGHIJKLMNOPQRSTUVWXYZ0123456789".toCharArray();

    public static final class TokenEntry {
        private final String token;
        private final UUID playerId;
        private final String playerName;
        private final String boundIp;
        private final String versionTarget;
        private final long expiresAtMs;
        private final int maxUses;
        private int uses;

        TokenEntry(String token, UUID playerId, String playerName, String boundIp,
                   String versionTarget, long expiresAtMs, int maxUses) {
            this.token = token;
            this.playerId = playerId;
            this.playerName = playerName;
            this.boundIp = boundIp;
            this.versionTarget = versionTarget;
            this.expiresAtMs = expiresAtMs;
            this.maxUses = maxUses;
            this.uses = 0;
        }

        public String getToken() { return token; }
        public UUID getPlayerId() { return playerId; }
        public String getPlayerName() { return playerName; }
        public String getBoundIp() { return boundIp; }
        public String getVersionTarget() { return versionTarget; }
        public long getExpiresAtMs() { return expiresAtMs; }

        synchronized boolean tryConsume(String clientIp, long now, boolean countUse) {
            if (now > expiresAtMs) {
                return false;
            }
            if (boundIp != null && !boundIp.isEmpty() && !boundIp.equals(clientIp)) {
                return false;
            }
            if (countUse) {
                if (maxUses > 0 && uses >= maxUses) {
                    return false;
                }
                uses++;
            }
            return true;
        }

        synchronized boolean isExhausted(long now) {
            return now > expiresAtMs || (maxUses > 0 && uses >= maxUses);
        }
    }

    private final Map<String, TokenEntry> tokens = new ConcurrentHashMap<>();

    public String createToken(UUID playerId, String playerName, String ip, String versionTarget,
                              int ttlSeconds, int maxUses) {
        cleanupExpired();
        String token = generateToken(32);
        long ttlMs = Math.max(10, ttlSeconds) * 1000L;
        TokenEntry entry = new TokenEntry(token, playerId, playerName, ip,
                versionTarget, System.currentTimeMillis() + ttlMs, Math.max(0, maxUses));
        tokens.put(token, entry);
        return token;
    }

    public TokenEntry validate(String token, String clientIp, boolean consumeUse) {
        if (token == null || token.isEmpty()) {
            return null;
        }
        TokenEntry entry = tokens.get(token);
        if (entry == null) {
            return null;
        }
        long now = System.currentTimeMillis();
        boolean ok = entry.tryConsume(clientIp, now, consumeUse);
        if (!ok || entry.isExhausted(now)) {
            if (entry.isExhausted(now)) {
                tokens.remove(token);
            }
        }
        return ok ? entry : null;
    }

    public void cleanupExpired() {
        long now = System.currentTimeMillis();
        Iterator<Map.Entry<String, TokenEntry>> it = tokens.entrySet().iterator();
        while (it.hasNext()) {
            if (it.next().getValue().isExhausted(now)) {
                it.remove();
            }
        }
    }

    public int getActiveCount() {
        cleanupExpired();
        return tokens.size();
    }

    private String generateToken(int length) {
        char[] out = new char[length];
        for (int i = 0; i < length; i++) {
            out[i] = ALPHABET[RANDOM.nextInt(ALPHABET.length)];
        }
        return new String(out);
    }
}
