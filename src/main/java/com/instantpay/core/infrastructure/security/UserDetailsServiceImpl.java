package com.instantpay.core.infrastructure.security;

import com.instantpay.core.domain.model.User;
import com.instantpay.core.domain.repository.UserRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.security.core.userdetails.UsernameNotFoundException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.UUID;

/**
 * Implementação do UserDetailsService para Spring Security.
 *
 * <p>Busca usuário por ID (extraído do JWT) e retorna UserDetails.
 *
 * @author InstantPay Team
 * @since 1.0.0
 */
@Service
@RequiredArgsConstructor
public class UserDetailsServiceImpl implements UserDetailsService {

    private final UserRepository userRepository;

    @Override
    @Transactional(readOnly = true)
    public UserDetails loadUserByUsername(String username) throws UsernameNotFoundException {
        UUID userId;
        try {
            userId = UUID.fromString(username);
        } catch (IllegalArgumentException e) {
            throw new UsernameNotFoundException("Invalid user ID format: " + username);
        }

        return userRepository.findById(userId)
                .filter(User::getActive)
                .map(this::buildUserDetails)
                .orElseThrow(() -> new UsernameNotFoundException("User not found: " + username));
    }

    private UserDetails buildUserDetails(User user) {
        // Autoridades: papel de negócio (COMMON/MERCHANT) + papel administrativo
        // (USER/ADMIN). O papel administrativo é independente do tipo do
        // cliente: sem ele, nenhum endpoint administrativo (ex.: Prometheus)
        // seria acessível a qualquer usuário do sistema.
        var authorities = new java.util.ArrayList<org.springframework.security.core.GrantedAuthority>();
        authorities.add(new org.springframework.security.core.authority.SimpleGrantedAuthority(
                "ROLE_" + user.getType().name()));
        authorities.add(new org.springframework.security.core.authority.SimpleGrantedAuthority(
                "ROLE_" + (user.getRole() == null
                        ? com.instantpay.core.domain.model.UserRole.USER
                        : user.getRole()).name()));

        return org.springframework.security.core.userdetails.User
                .withUsername(user.getId().toString())
                .password(user.getPasswordHash())
                .authorities(authorities)
                .accountExpired(false)
                .accountLocked(!user.getActive())
                .credentialsExpired(false)
                .disabled(!user.getActive())
                .build();
    }
}