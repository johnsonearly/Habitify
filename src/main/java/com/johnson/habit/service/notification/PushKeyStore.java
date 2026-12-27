package com.johnson.habit.service.notification;

import com.johnson.habit.entity.PushKeys;
import com.johnson.habit.repository.PushKeysRepository;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Component;

/**
 * The server's VAPID keys. Configured ones win. Otherwise the server makes a pair the first time and keeps
 * using it: browsers are tied to the pair they signed up with, so it must survive restarts.
 */
@Component
@Slf4j
public class PushKeyStore {
    private final PushKeys keys;

    public PushKeyStore(PushKeysRepository stored,
                        @Value("${push.vapid.public-key:}") String publicKey,
                        @Value("${push.vapid.private-key:}") String privateKey) {
        if (publicKey.isBlank() != privateKey.isBlank()) {
            log.warn("Only one of the two VAPID keys is configured, so both are ignored");
        }
        keys = publicKey.isBlank() || privateKey.isBlank()
                ? stored.findById(PushKeys.ONLY_ID).orElseGet(() -> create(stored))
                : new PushKeys(PushKeys.ONLY_ID, publicKey.trim(), privateKey.trim());
    }

    private static PushKeys create(PushKeysRepository stored) {
        String[] pair = PushEncryption.newKeyPair();
        try {
            PushKeys created = stored.saveAndFlush(new PushKeys(PushKeys.ONLY_ID, pair[0], pair[1]));
            log.info("Created this server's key pair for browser notifications");
            return created;
        } catch (DataIntegrityViolationException e) {
            return stored.findById(PushKeys.ONLY_ID).orElseThrow(() -> e); // another server was first
        }
    }

    String publicKey() {
        return keys.getPublicKey();
    }

    String privateKey() {
        return keys.getPrivateKey();
    }
}
