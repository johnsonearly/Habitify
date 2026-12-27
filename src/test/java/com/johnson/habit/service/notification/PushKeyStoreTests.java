package com.johnson.habit.service.notification;

import com.johnson.habit.repository.PushKeysRepository;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;

import java.math.BigInteger;
import java.security.interfaces.ECPrivateKey;
import java.security.interfaces.ECPublicKey;
import java.security.Signature;

import static org.junit.jupiter.api.Assertions.*;

/** Nothing is configured here, as on a developer's machine. */
@SpringBootTest(properties = "spring.datasource.url=jdbc:h2:mem:push-keys;MODE=PostgreSQL;DB_CLOSE_DELAY=-1")
class PushKeyStoreTests {
    @Autowired PushKeysRepository stored;
    @Autowired PushSender sender;

    @Test
    void aServerWithoutKeysMakesOnePairAndKeepsIt() {
        String first = sender.publicKey();
        assertNotNull(first);
        assertEquals(1, stored.count());
        assertEquals(first, new PushKeyStore(stored, "", "").publicKey()); // the next start
        assertEquals(first, new PushKeyStore(stored, "only-one", "").publicKey());
        assertEquals(1, stored.count());
    }

    @Test
    void configuredKeysWin() {
        PushKeyStore keys = new PushKeyStore(stored, " pub ", " priv ");
        assertEquals("pub", keys.publicKey());
        assertEquals("priv", keys.privateKey());
    }

    @Test
    void theTwoHalvesBelongTogether() throws Exception {
        for (int i = 0; i < 50; i++) {
            String[] pair = PushEncryption.newKeyPair();
            ECPublicKey publicKey = PushEncryption.publicKey(pair[0]);
            ECPrivateKey privateKey = PushEncryption.privateKey(pair[1]);
            assertEquals(1, privateKey.getS().compareTo(BigInteger.ZERO));
            Signature signature = Signature.getInstance("SHA256withECDSA");
            signature.initSign(privateKey);
            signature.update(new byte[]{1, 2, 3});
            byte[] signed = signature.sign();
            signature.initVerify(publicKey);
            signature.update(new byte[]{1, 2, 3});
            assertTrue(signature.verify(signed));
        }
    }
}
