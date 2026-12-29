package ilenreste.unpeu.recettesback.controllers.users;

import ilenreste.unpeu.recettesback.exceptions.handlers.ApiExceptionHandler;
import ilenreste.unpeu.recettesback.models.users.CustomUserDetails;
import ilenreste.unpeu.recettesback.properties.JwtProperties;
import ilenreste.unpeu.recettesback.repositories.users.UsersRepository;
import ilenreste.unpeu.recettesback.services.users.AdminActionJournal;
import ilenreste.unpeu.recettesback.services.users.AdminSpace;
import ilenreste.unpeu.recettesback.services.users.ClientAddressResolver;
import ilenreste.unpeu.recettesback.services.users.LoginService;
import ilenreste.unpeu.recettesback.services.users.PasswordResetService;
import ilenreste.unpeu.recettesback.services.users.SignInService;
import ilenreste.unpeu.recettesback.services.users.TokenIssuer;
import ilenreste.unpeu.recettesback.services.users.TwoFactorPolicy;
import ilenreste.unpeu.recettesback.services.users.TwoFactorVerifier;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.oauth2.jwt.JwtEncoder;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import java.time.Clock;
import java.util.List;

import static ilenreste.unpeu.recettesback.support.HttpTestSupport.emailOfLength;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class AuthenticationControllerTest {

    private PasswordResetService passwordResetService;
    private LoginService loginService;
    private JwtEncoder jwtEncoder;
    private MockMvc mockMvc;

    @BeforeEach
    void setUp() {
        passwordResetService = mock(PasswordResetService.class);
        loginService = mock(LoginService.class);
        jwtEncoder = mock(JwtEncoder.class);
        AuthenticationController controller = new AuthenticationController(
                loginService,
                new SignInService(mock(TwoFactorPolicy.class), mock(TwoFactorVerifier.class), mock(AdminSpace.class),
                        mock(AdminActionJournal.class),
                        new TokenIssuer(jwtEncoder, new JwtProperties(null, "https://recettes.test"),
                                Clock.systemUTC()),
                        mock(JwtDecoder.class), mock(UsersRepository.class), mock(ClientAddressResolver.class),
                        Clock.systemUTC()),
                passwordResetService
        );
        // The controller no longer maps exceptions itself; the global advice does.
        mockMvc = MockMvcBuilders.standaloneSetup(controller)
                .setControllerAdvice(new ApiExceptionHandler())
                .build();
    }

    private Authentication mockAuthentication(String id, boolean authenticated, boolean enabled) {
        CustomUserDetails userDetails = mock(CustomUserDetails.class);
        when(userDetails.getId()).thenReturn(id);
        when(userDetails.getUsername()).thenReturn("jane");
        when(userDetails.isEnabled()).thenReturn(enabled);
        List<GrantedAuthority> authorities = List.of(new SimpleGrantedAuthority("USER"));
        doReturn(authorities).when(userDetails).getAuthorities();

        Authentication auth = mock(Authentication.class);
        when(auth.getPrincipal()).thenReturn(userDetails);
        when(auth.isAuthenticated()).thenReturn(authenticated);
        return auth;
    }

    @Test
    void login_returnsToken_whenCredentialsAreValid() throws Exception {
        Authentication auth = mockAuthentication("user-1", true, true);
        when(loginService.authenticate(any(), any())).thenReturn(auth);
        Jwt jwt = mock(Jwt.class);
        when(jwt.getTokenValue()).thenReturn("signed-jwt-token");
        when(jwtEncoder.encode(any())).thenReturn(jwt);

        mockMvc.perform(post("/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"username":"jane","password":"Password1234!"}
                                """))
                .andExpect(status().isOk())
                .andExpect(content().string("signed-jwt-token"));
    }

    @Test
    void login_returns401_whenUserIsDisabled() throws Exception {
        Authentication auth = mockAuthentication("user-1", true, false);
        when(loginService.authenticate(any(), any())).thenReturn(auth);

        mockMvc.perform(post("/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"username":"jane","password":"Password1234!"}
                                """))
                .andExpect(status().isUnauthorized());

        verifyNoInteractions(jwtEncoder);
    }

    @Test
    void login_returns401_whenAuthenticationIsNotAuthenticated() throws Exception {
        Authentication auth = mockAuthentication("user-1", false, true);
        when(loginService.authenticate(any(), any())).thenReturn(auth);

        mockMvc.perform(post("/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"username":"jane","password":"Password1234!"}
                                """))
                .andExpect(status().isUnauthorized());

        verifyNoInteractions(jwtEncoder);
    }

    @Test
    void login_returns500_whenPrincipalHasNoId() throws Exception {
        Authentication auth = mockAuthentication(null, true, true);
        when(loginService.authenticate(any(), any())).thenReturn(auth);

        mockMvc.perform(post("/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"username":"jane","password":"Password1234!"}
                                """))
                .andExpect(status().isInternalServerError());

        verifyNoInteractions(jwtEncoder);
    }

    @Test
    void reinitPassword_returnsAccepted_whenRequestSucceeds() throws Exception {
        mockMvc.perform(post("/auth/reinit-password")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"jane@example.com\"}"))
                .andExpect(status().isAccepted());

        verify(passwordResetService).requestReset("jane@example.com");
    }

    @Test
    void reinitPassword_returns500_whenServiceThrowsUnexpectedly() throws Exception {
        doThrow(new RuntimeException("mail server down")).when(passwordResetService).requestReset(anyString());

        mockMvc.perform(post("/auth/reinit-password")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"jane@example.com\"}"))
                .andExpect(status().isInternalServerError());
    }

    @Test
    void reinitPassword_acceptsAnEmailOfTheMaximumLength_andRefusesOneCharacterMore() throws Exception {
        String maximum = emailOfLength("jane", 254);
        mockMvc.perform(post("/auth/reinit-password")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"%s\"}".formatted(maximum)))
                .andExpect(status().isAccepted());
        verify(passwordResetService).requestReset(maximum);

        mockMvc.perform(post("/auth/reinit-password")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"%s\"}".formatted(emailOfLength("jane", 255))))
                .andExpect(status().isBadRequest());
        verifyNoMoreInteractions(passwordResetService);
    }

    @Test
    void reinitPassword_returns400_whenEmailIsBlank() throws Exception {
        mockMvc.perform(post("/auth/reinit-password")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"\"}"))
                .andExpect(status().isBadRequest());

        verifyNoInteractions(passwordResetService);
    }
}
