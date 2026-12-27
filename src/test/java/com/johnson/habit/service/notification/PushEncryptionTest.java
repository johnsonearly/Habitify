package com.johnson.habit.service.notification;

import org.junit.jupiter.api.Test;

import java.nio.charset.StandardCharsets;
import java.security.KeyPair;
import java.util.Base64;

import static org.junit.jupiter.api.Assertions.*;

class PushEncryptionTest {

    /** The worked example in RFC 8291, section 5 and appendix A. */
    @Test
    void matchesTheExampleInTheStandard() throws Exception {
        KeyPair sender = new KeyPair(
                PushEncryption.publicKey("BP4z9KsN6nGRTbVYI_c7VJSPQTBtkgcy27mlmlMoZIIgDll6e3vCYLocInmYWAmS6TlzAC8wEqKK6PBru3jl7A8"),
                PushEncryption.privateKey("yfWPiYE-n46HLnH0KqZOF1fJJU3MYrct3AELtAQ-oRw"));
        byte[] message = PushEncryption.encrypt("When I grow up, I want to be a watermelon".getBytes(StandardCharsets.US_ASCII),
                "BCVxsr7N_eNgVRqvHtD0zTZsEc6-VV-JvLexhqUzORcxaOzi6-AYWXvTBHm4bjyPjs7Vd8pZGH6SRpkNtoIAiw4",
                "BTBZMqHH6r4Tts7J_aSIgg", sender, Base64.getUrlDecoder().decode("DGv6ra1nlYgDCS1FRnbzlw"));

        byte[] header = Base64.getUrlDecoder().decode("DGv6ra1nlYgDCS1FRnbzlwAAEABBBP4z9KsN6nGRTbVYI_c7VJSPQTBtkgcy27mlmlMoZIIgDll6e3vCYLocInmYWAmS6TlzAC8wEqKK6PBru3jl7A8");
        byte[] ciphertext = Base64.getUrlDecoder().decode("8pfeW0KbunFT06SuDKoJH9Ql87S1QUrdirN6GcG7sFz1y1sqLgVi1VhjVkHsUoEsbI_0LpXMuGvnzQ");
        assertArrayEquals(header, java.util.Arrays.copyOf(message, header.length));
        assertArrayEquals(ciphertext, java.util.Arrays.copyOfRange(message, header.length, message.length));
    }

    @Test
    void rejectsPointsThatAreNotOnTheCurve() {
        byte[] point = new byte[65];
        point[0] = 4;
        point[1] = 1;
        assertThrows(IllegalArgumentException.class,
                () -> PushEncryption.publicKey(Base64.getUrlEncoder().withoutPadding().encodeToString(point)));
    }
}
