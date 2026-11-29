package at.technikum.api;

import at.technikum.api.service.JwtService;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.JwtException;
import io.jsonwebtoken.io.Encoders;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.security.core.userdetails.User;
import org.springframework.test.util.ReflectionTestUtils;
import java.time.Instant;
import java.util.Date;
import javax.crypto.SecretKey;
import static org.junit.jupiter.api.Assertions.*;

class JwtServiceTest {
    private final SecretKey key = Jwts.SIG.HS256.key().build();
    private final JwtService service = new JwtService();

    JwtServiceTest() {
        ReflectionTestUtils.setField(service, "secret", Encoders.BASE64.encode(key.getEncoded()));
    }

    @Test
    void generatedTokenIdentifiesUserAndExpiresAfterOneHour() {
        String token = service.generateToken("alice");
        var claims = Jwts.parser().verifyWith(key).build().parseSignedClaims(token).getPayload();
        assertEquals("alice", service.extractUsername(token));
        assertEquals(3_600_000, claims.getExpiration().getTime() - claims.getIssuedAt().getTime());
        assertTrue(service.isTokenValid(token, user("alice")));
        assertFalse(service.isTokenValid(token, user("bob")));
    }

    @Test
    void rejectsExpiredToken() {
        String token = Jwts.builder().subject("alice")
                .expiration(Date.from(Instant.now().minusSeconds(60))).signWith(key).compact();
        assertFalse(service.isTokenValid(token, user("alice")));
        assertThrows(JwtException.class, () -> service.extractUsername(token));
    }

    @Test
    void rejectsTokenSignedWithAnotherKey() {
        String token = Jwts.builder().subject("alice").signWith(Jwts.SIG.HS256.key().build()).compact();
        assertFalse(service.isTokenValid(token, user("alice")));
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "not-a-jwt", "a.b.c"})
    void rejectsMalformedToken(String token) {
        assertFalse(service.isTokenValid(token, user("alice")));
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "   ", "c2hvcnQ="})
    void rejectsMissingOrTooShortSigningKey(String secret) {
        ReflectionTestUtils.setField(service, "secret", secret);
        assertThrows(IllegalStateException.class, () -> service.generateToken("alice"));
    }

    private org.springframework.security.core.userdetails.UserDetails user(String name) {
        return User.withUsername(name).password("unused").roles("USER").build();
    }
}
