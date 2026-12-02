package edu.bsu.campus;

import java.io.Serializable;
import java.util.*;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.core.userdetails.UserDetails;

public final class Access {
  public enum Role {
    ADMIN,
    REGISTRAR,
    TEACHER,
    STUDENT
  }

  public record Principal(UUID id, Role role, long version, boolean mustChangePassword)
      implements Serializable, UserDetails {
    @Override
    public Collection<? extends GrantedAuthority> getAuthorities() {
      return List.of(new SimpleGrantedAuthority("ROLE_" + role));
    }

    @Override
    public String getUsername() {
      return id.toString();
    }

    @Override
    public String getPassword() {
      return "";
    }
  }

  public static Principal actor() {
    var auth = SecurityContextHolder.getContext().getAuthentication();
    if (auth == null || !(auth.getPrincipal() instanceof Principal p))
      throw new ApiException(
          org.springframework.http.HttpStatus.UNAUTHORIZED, "UNAUTHENTICATED", "Please sign in.");
    return p;
  }

  public static Principal roles(Role... roles) {
    Principal p = actor();
    if (Arrays.stream(roles).noneMatch(r -> r == p.role())) throw ApiException.forbidden();
    return p;
  }

  public static boolean registrar(Principal p) {
    return p.role() == Role.ADMIN || p.role() == Role.REGISTRAR;
  }

  private Access() {}
}
