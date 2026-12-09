package kore.notification.config.security;

import static org.junit.jupiter.api.Assertions.assertEquals;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockFilterChain;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.test.util.ReflectionTestUtils;

import com.auth0.jwt.JWT;
import com.auth0.jwt.algorithms.Algorithm;

class NotificationJwtAuthenticationFilterTest {

    private static final String SECRET = "test-secret-for-notification-tests";

    @AfterEach
    void clearSecurityContext() {
        SecurityContextHolder.clearContext();
    }

    @Test
    void authenticatesUsingTheSignedUserIdClaim() throws Exception {
        NotificationJwtAuthenticationFilter filter = new NotificationJwtAuthenticationFilter();
        ReflectionTestUtils.setField(filter, "secret", SECRET);
        String token = JWT.create()
                .withIssuer("auth-api")
                .withSubject("user@example.com")
                .withClaim("userId", 42L)
                .sign(Algorithm.HMAC256(SECRET));
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.addHeader("Authorization", "Bearer " + token);

        filter.doFilter(request, new MockHttpServletResponse(), new MockFilterChain());

        assertEquals(42L, SecurityContextHolder.getContext().getAuthentication().getPrincipal());
    }
}
