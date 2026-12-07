package com.exemple.calcul.rpc;

import io.grpc.Status;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.grpc.server.exception.GrpcExceptionHandler;

@Configuration
public class CalculGrpcConfig {

    @Bean
    GrpcExceptionHandler calculExceptionHandler() {
        return exception -> {
            if (exception instanceof ArithmeticException
                    || exception instanceof IllegalArgumentException) {
                return Status.INVALID_ARGUMENT
                        .withDescription("Erreur : " + exception.getMessage())
                        .asException();
            }
            return null;
        };
    }
}
