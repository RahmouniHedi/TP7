package com.exemple.historique.config;

import lombok.Getter;
import lombok.Setter;
import lombok.ToString;
import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties(prefix = "historique")
@Getter
@Setter
@ToString
public class HistoriqueParams {
    private int maxOperations;
    private String message;
}
