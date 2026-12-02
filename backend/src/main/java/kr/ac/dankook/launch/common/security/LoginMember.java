package kr.ac.dankook.launch.common.security;

import java.util.*;
import org.springframework.security.core.*;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.userdetails.UserDetails;

public class LoginMember implements UserDetails {
  private final long memberId;
  private final String email, name, role, passwordHash;

  public LoginMember(long memberId, String email, String name, String role, String passwordHash) {
    this.memberId = memberId;
    this.email = email;
    this.name = name;
    this.role = role;
    this.passwordHash = passwordHash;
  }

  public long memberId() {
    return memberId;
  }

  public String name() {
    return name;
  }

  public boolean isAdmin() {
    return "ADMIN".equals(role);
  }

  public String getUsername() {
    return email;
  }

  public String getPassword() {
    return passwordHash;
  }

  public Collection<? extends GrantedAuthority> getAuthorities() {
    return List.of(new SimpleGrantedAuthority("ROLE_" + role));
  }
}
