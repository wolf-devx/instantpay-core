package com.instantpay.core.infrastructure.security;

import com.instantpay.core.domain.model.User;
import com.instantpay.core.domain.model.UserRole;
import com.instantpay.core.domain.repository.UserRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.util.Optional;

/**
 * Bootstrap do papel administrativo.
 *
 * <p>Os endpoints administrativos do actuator (métricas Prometheus, loggers,
 * thread dump) exigem {@code ROLE_ADMIN}. Como o papel administrativo é
 * independente do tipo do cliente, ele precisa de uma forma explícita de
 * atribuição — sem "¿promover no banco manualmente" e sem embutir senha de
 * administrador em variável de ambiente.
 *
 * <p>Quando {@code app.security.bootstrap-admin.document} está definido, o
 * usuário correspondente é promovido a {@link UserRole#ADMIN} na inicialização.
 * O usuário <strong>precisa já existir</strong>: o bootstrap apenas promove,
 * nunca cria contas (e portanto nunca manipula senhas).
 *
 * <p>Para promover manualmente:
 * {@code UPDATE users SET role = 'ADMIN' WHERE document = '<cpf|cnpj>';}
 *
 * @author InstantPay Team
 * @since 1.0.0
 */
@Component
@RequiredArgsConstructor
@Slf4j
public class BootstrapAdminInitializer implements ApplicationRunner {

    private final UserRepository userRepository;

    /**
     * Documento (CPF/CNPJ) do usuário a promover. Vazio (padrão) desativa o
     * bootstrap.
     */
    @Value("${app.security.bootstrap-admin.document:}")
    private String bootstrapAdminDocument;

    @Override
    @Transactional
    public void run(ApplicationArguments args) {
        if (bootstrapAdminDocument == null || bootstrapAdminDocument.isBlank()) {
            return;
        }

        String document = bootstrapAdminDocument.trim();
        Optional<User> user = userRepository.findByDocument(document);

        if (user.isEmpty()) {
            log.warn("Bootstrap admin: nenhum usuário encontrado com o documento {}. "
                    + "Cadastre o usuário antes ou promova manualmente com "
                    + "UPDATE users SET role = 'ADMIN' WHERE document = '{}';", document, document);
            return;
        }

        User admin = user.get();
        if (admin.getRole() == UserRole.ADMIN) {
            log.info("Bootstrap admin: usuário {} já possui ROLE_ADMIN", document);
            return;
        }

        admin.grantAdminRole();
        userRepository.save(admin);
        log.info("Bootstrap admin: usuário {} promovido para ROLE_ADMIN", document);
    }
}
