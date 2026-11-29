package at.technikum.api;

import at.technikum.api.filter.JwtAuthFilter;
import at.technikum.api.service.JwtService;
import io.jsonwebtoken.JwtException;
import jakarta.servlet.FilterChain;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.core.userdetails.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class JwtAuthFilterTest {
    private final UserDetailsService users = mock(UserDetailsService.class);
    private final JwtService jwt = mock(JwtService.class);
    private final JwtAuthFilter filter = new JwtAuthFilter(users, jwt);
    private final FilterChain chain = mock(FilterChain.class);
    private final MockHttpServletRequest request = new MockHttpServletRequest("GET", "/document");
    private final MockHttpServletResponse response = new MockHttpServletResponse();
    private final UserDetails user = User.withUsername("alice").password("unused").roles("USER").build();

    @AfterEach
    void clearSecurityContext() { SecurityContextHolder.clearContext(); }

    @ParameterizedTest
    @NullSource
    @ValueSource(strings = {"Basic abc", "Bearer ", "Bearer    "})
    void ignoresMissingOrUnsupportedToken(String header) throws Exception {
        runFilter(header);
        assertNull(SecurityContextHolder.getContext().getAuthentication());
        verifyNoInteractions(jwt, users);
    }

    @Test
    void validTokenAuthenticatesUserWithAuthorities() throws Exception {
        when(jwt.extractUsername("token")).thenReturn("alice");
        when(users.loadUserByUsername("alice")).thenReturn(user);
        when(jwt.isTokenValid("token", user)).thenReturn(true);
        runFilter("Bearer  token ");
        var authentication = SecurityContextHolder.getContext().getAuthentication();
        assertNotNull(authentication);
        assertSame(user, authentication.getPrincipal());
        assertTrue(authentication.isAuthenticated());
        assertEquals(user.getAuthorities(), authentication.getAuthorities());
        assertNull(authentication.getCredentials());
    }

    @Test
    void preservesExistingAuthentication() throws Exception {
        var existing = new UsernamePasswordAuthenticationToken(user, null, user.getAuthorities());
        SecurityContextHolder.getContext().setAuthentication(existing);
        runFilter("Bearer token");
        assertSame(existing, SecurityContextHolder.getContext().getAuthentication());
        verifyNoInteractions(jwt, users);
    }

    @Test
    void invalidTokenDoesNotAuthenticate() throws Exception {
        when(jwt.extractUsername("token")).thenReturn("alice");
        when(users.loadUserByUsername("alice")).thenReturn(user);
        when(jwt.isTokenValid("token", user)).thenReturn(false);
        runFilter("Bearer token");
        assertNull(SecurityContextHolder.getContext().getAuthentication());
    }

    @Test
    void unknownUserDoesNotBreakFilterChain() throws Exception {
        when(jwt.extractUsername("token")).thenReturn("alice");
        when(users.loadUserByUsername("alice")).thenThrow(new UsernameNotFoundException("missing"));
        runFilter("Bearer token");
        assertNull(SecurityContextHolder.getContext().getAuthentication());
    }

    @Test
    void malformedTokenDoesNotBreakFilterChain() throws Exception {
        when(jwt.extractUsername("token")).thenThrow(new JwtException("invalid"));
        runFilter("Bearer token");
        assertNull(SecurityContextHolder.getContext().getAuthentication());
        verifyNoInteractions(users);
    }

    private void runFilter(String header) throws Exception {
        if (header != null) request.addHeader("Authorization", header);
        filter.doFilter(request, response, chain);
        verify(chain).doFilter(request, response);
    }
}
