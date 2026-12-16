package com.instantpay.core.application.port.in;

import com.instantpay.core.application.port.in.CreateUserCommand;
import com.instantpay.core.application.dto.UserResponse;
import com.instantpay.core.domain.model.UserType;

/**
 * Porta de Entrada (Use Case) para Criação de Usuário.
 *
 * <p>Define o contrato para o caso de uso de cadastro de usuários.
 * Implementado na camada de application (service).
 *
 * @author InstantPay Team
 * @since 1.0.0
 */
public interface CreateUserUseCase {

    /**
     * Executa o cadastro de um novo usuário.
     *
     * @param command dados do comando de criação
     * @return resposta com dados do usuário criado
     * @throws UserAlreadyExistsException se documento ou e-mail já existirem
     * @throws InvalidDocumentException se documento for inválido
     */
    UserResponse execute(CreateUserCommand command);

    /**
     * Comando para criação de usuário COMMON (Pessoa Física).
     */
    record CreateCommonUserCommand(
            String cpf,
            String email,
            String fullName,
            String password
    ) implements CreateUserCommand {
        @Override
        public UserType userType() {
            return UserType.COMMON;
        }

        @Override
        public String document() {
            return cpf;
        }

        @Override
        public String email() {
            return email;
        }

        @Override
        public String fullName() {
            return fullName;
        }

        @Override
        public String password() {
            return password;
        }
    }

    /**
     * Comando para criação de usuário MERCHANT (Pessoa Jurídica).
     */
    record CreateMerchantUserCommand(
            String cnpj,
            String email,
            String fullName,
            String password
    ) implements CreateUserCommand {
        @Override
        public UserType userType() {
            return UserType.MERCHANT;
        }

        @Override
        public String document() {
            return cnpj;
        }

        @Override
        public String email() {
            return email;
        }

        @Override
        public String fullName() {
            return fullName;
        }

        @Override
        public String password() {
            return password;
        }
    }
}