package edu.bsu.campus;

import jakarta.servlet.*;
import jakarta.servlet.http.*;
import java.io.IOException;
import java.util.*;
import org.springframework.context.annotation.*;
import org.springframework.core.env.Environment;
import org.springframework.security.authentication.*;
import org.springframework.security.authentication.dao.DaoAuthenticationProvider;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.core.userdetails.*;
import org.springframework.security.crypto.password.*;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.context.*;
import org.springframework.security.web.csrf.*;
import org.springframework.web.cors.*;
import org.springframework.web.filter.OncePerRequestFilter;
import tools.jackson.databind.ObjectMapper;

@Configuration
public class SecurityConfig {
  @Bean
  org.springframework.session.web.http.CookieSerializer sessionCookie(Environment env) {
    var cookie = new org.springframework.session.web.http.DefaultCookieSerializer();
    cookie.setCookieName("CAMPUSSESSION");
    cookie.setUseHttpOnlyCookie(true);
    cookie.setSameSite("Lax");
    cookie.setCookiePath("/");
    cookie.setUseSecureCookie(
        env.getProperty("server.servlet.session.cookie.secure", Boolean.class, false));
    return cookie;
  }

  @Bean
  static PasswordEncoder passwordEncoder() {
    var encoder =
        new Pbkdf2PasswordEncoder(
            "", 16, 600000, Pbkdf2PasswordEncoder.SecretKeyFactoryAlgorithm.PBKDF2WithHmacSHA256);
    return new DelegatingPasswordEncoder("pbkdf2-sha256-v1", Map.of("pbkdf2-sha256-v1", encoder));
  }

  @Bean
  UserDetailsService userDetailsService(Accounts accounts) {
    return name -> {
      var r =
          accounts
              .login(name)
              .orElseThrow(() -> new UsernameNotFoundException("Invalid credentials"));
      return User.withUsername(Db.str(r, "id"))
          .password(Db.str(r, "password_hash"))
          .roles(Db.str(r, "role"))
          .disabled(!Db.bool(r, "enabled"))
          .build();
    };
  }

  @Bean
  SecurityFilterChain security(
      HttpSecurity http,
      UserDetailsService users,
      PasswordEncoder passwords,
      Accounts accounts,
      Audit audit,
      RateLimiter limiter,
      ObjectMapper json,
      Environment env)
      throws Exception {
    var provider = new DaoAuthenticationProvider(users);
    provider.setPasswordEncoder(passwords);
    var contextRepository = new HttpSessionSecurityContextRepository();
    http.authenticationProvider(provider)
        .securityContext(c -> c.securityContextRepository(contextRepository))
        .cors(c -> c.configurationSource(cors(env)))
        .csrf(c -> c.csrfTokenRepository(new HttpSessionCsrfTokenRepository()))
        .authorizeHttpRequests(
            a ->
                a.dispatcherTypeMatchers(DispatcherType.ERROR)
                    .permitAll()
                    .requestMatchers(
                        "/health",
                        "/api/v1/auth/csrf",
                        "/api/v1/auth/login",
                        "/api/v1/privacy-notice",
                        "/docs",
                        "/swagger-ui/**",
                        "/api-docs/**")
                    .permitAll()
                    .anyRequest()
                    .authenticated())
        .sessionManagement(s -> s.sessionFixation(f -> f.changeSessionId()))
        .exceptionHandling(
            e ->
                e.authenticationEntryPoint(
                        (req, res, ex) ->
                            write(json, req, res, 401, "UNAUTHENTICATED", "Please sign in."))
                    .accessDeniedHandler(
                        (req, res, ex) ->
                            write(
                                json,
                                req,
                                res,
                                403,
                                ex instanceof CsrfException ? "CSRF_INVALID" : "FORBIDDEN",
                                "The request was not permitted.")))
        .formLogin(
            f ->
                f.loginProcessingUrl("/api/v1/auth/login")
                    .usernameParameter("loginName")
                    .successHandler(
                        (req, res, authentication) -> {
                          UUID id = UUID.fromString(authentication.getName());
                          var principal = accounts.principal(id);
                          var context = SecurityContextHolder.createEmptyContext();
                          context.setAuthentication(
                              UsernamePasswordAuthenticationToken.authenticated(
                                  principal, null, principal.getAuthorities()));
                          SecurityContextHolder.setContext(context);
                          contextRepository.saveContext(context, req, res);
                          audit.record(id, "LOGIN", "USER", id);
                          res.setContentType("application/json");
                          json.writeValue(res.getOutputStream(), accounts.view(id));
                        })
                    .failureHandler(
                        (req, res, ex) -> {
                          audit.event(null, "LOGIN_FAILED", "AUTH", null, "DENIED");
                          write(
                              json,
                              req,
                              res,
                              401,
                              "INVALID_CREDENTIALS",
                              "Invalid login name or password.");
                        }))
        .logout(
            l ->
                l.logoutUrl("/api/v1/auth/logout")
                    .deleteCookies("CAMPUSSESSION")
                    .logoutSuccessHandler(
                        (req, res, auth) -> {
                          if (auth != null && auth.getPrincipal() instanceof Access.Principal p)
                            audit.record(p.id(), "LOGOUT", "USER", p.id());
                          res.setStatus(204);
                        }))
        .requestCache(c -> c.disable())
        .httpBasic(c -> c.disable());
    http.addFilterBefore(
        new OncePerRequestFilter() {
          protected void doFilterInternal(
              HttpServletRequest req, HttpServletResponse res, FilterChain chain)
              throws ServletException, IOException {
            String path = req.getRequestURI();
            boolean allowed = true;
            if (path.equals("/api/v1/auth/csrf"))
              allowed = limiter.allow("csrf-ip", req.getRemoteAddr(), 60, 60);
            if (path.equals("/api/v1/auth/login") && req.getMethod().equals("POST")) {
              allowed = limiter.allow("login-ip", req.getRemoteAddr(), 30, 900);
              String name = req.getParameter("loginName");
              if (name != null && name.length() <= 64)
                allowed = limiter.allow("login-account", name, 10, 900) && allowed;
            }
            if (!allowed) {
              res.setHeader("Retry-After", "60");
              write(json, req, res, 429, "RATE_LIMITED", "Too many attempts. Try again later.");
              return;
            }
            chain.doFilter(req, res);
          }
        },
        CsrfFilter.class);
    http.addFilterAfter(
        new OncePerRequestFilter() {
          protected void doFilterInternal(
              HttpServletRequest req, HttpServletResponse res, FilterChain chain)
              throws ServletException, IOException {
            var auth = SecurityContextHolder.getContext().getAuthentication();
            if (auth != null && auth.getPrincipal() instanceof Access.Principal old) {
              Access.Principal current;
              try {
                current = accounts.principal(old.id());
              } catch (ApiException ex) {
                current = null;
              }
              if (current == null || current.version() != old.version()) {
                if (req.getSession(false) != null) req.getSession(false).invalidate();
                SecurityContextHolder.clearContext();
                write(json, req, res, 401, "SESSION_REVOKED", "Please sign in again.");
                return;
              }
              if (current.mustChangePassword()
                  && req.getRequestURI().startsWith("/api/v1/")
                  && !Set.of(
                          "/api/v1/auth/csrf",
                          "/api/v1/auth/password",
                          "/api/v1/auth/logout",
                          "/api/v1/me")
                      .contains(req.getRequestURI())) {
                write(
                    json,
                    req,
                    res,
                    403,
                    "PASSWORD_CHANGE_REQUIRED",
                    "Change your initial password first.");
                return;
              }
            }
            chain.doFilter(req, res);
          }
        },
        SecurityContextHolderFilter.class);
    return http.build();
  }

  private CorsConfigurationSource cors(Environment env) {
    var c = new CorsConfiguration();
    c.setAllowedOrigins(
        Arrays.stream(env.getProperty("app.allowed-origins", "").split(","))
            .map(String::strip)
            .filter(s -> !s.isEmpty())
            .toList());
    if (c.getAllowedOrigins().contains("*"))
      throw new IllegalStateException("Wildcard CORS is forbidden.");
    c.setAllowCredentials(true);
    c.setAllowedMethods(List.of("GET", "POST", "PUT", "PATCH", "DELETE", "OPTIONS"));
    c.setAllowedHeaders(List.of("Content-Type", "X-CSRF-TOKEN"));
    c.setExposedHeaders(List.of("X-Request-ID"));
    c.setMaxAge(3600L);
    var source = new UrlBasedCorsConfigurationSource();
    source.registerCorsConfiguration("/**", c);
    return source;
  }

  static void write(
      ObjectMapper json,
      HttpServletRequest req,
      HttpServletResponse res,
      int status,
      String code,
      String message)
      throws IOException {
    res.setStatus(status);
    res.setContentType("application/json");
    json.writeValue(res.getOutputStream(), ApiErrors.error(req, code, message, List.of()));
  }
}
