package com.exemple.calcul.controller;

import java.util.LinkedHashMap;
import java.util.Map;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.cloud.context.config.annotation.RefreshScope;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping({"/calcul/config", "/calcul-service/calcul/config"})
@RefreshScope
public class ConfigController {

    @Value("${calcul.max-operande}")
    private int maxOperande;

    @Value("${calcul.message}")
    private String message;

    @Value("${calculatrice.equipe}")
    private String equipe;

    @Value("${server.port}")
    private int port;

    @Value("${spring.profiles.active:default}")
    private String profil;

    @GetMapping
    public Map<String, Object> config() {
        Map<String, Object> reponse = new LinkedHashMap<>();
        reponse.put("service", "calcul-service");
        reponse.put("port", port);
        reponse.put("profil", profil);
        reponse.put("maxOperande", maxOperande);
        reponse.put("message", message);
        reponse.put("equipe", equipe);
        return reponse;
    }
}
