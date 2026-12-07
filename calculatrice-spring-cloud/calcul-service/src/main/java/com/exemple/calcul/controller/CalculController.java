package com.exemple.calcul.controller;

import com.exemple.calcul.model.Resultat;
import com.exemple.calcul.service.Calculatrice;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.cloud.context.config.annotation.RefreshScope;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/calcul")
@RefreshScope
public class CalculController {

    private final Calculatrice calculService;

    @Value("${server.port}")
    private int port;

    @Value("${calcul.max-operande}")
    private int maxOperande;

    public CalculController(Calculatrice calculService) {
        this.calculService = calculService;
    }

    @GetMapping(value = "/somme", produces = MediaType.TEXT_PLAIN_VALUE)
    public ResponseEntity<String> somme(@RequestParam("a") int a, @RequestParam("b") int b) {
        ResponseEntity<String> erreur = verifierLimite(a, b);
        if (erreur != null) return erreur;
        System.out.println("[calcul-service:" + port + "] somme " + a + "+" + b);
        int result = calculService.somme(a, b);
        return ResponseEntity.ok(String.valueOf(result));
    }

    @GetMapping(value = "/soustraction", produces = MediaType.TEXT_PLAIN_VALUE)
    public ResponseEntity<String> soustraction(@RequestParam("a") int a, @RequestParam("b") int b) {
        ResponseEntity<String> erreur = verifierLimite(a, b);
        if (erreur != null) return erreur;
        System.out.println("[calcul-service:" + port + "] soustraction " + a + "-" + b);
        int result = calculService.soustraction(a, b);
        return ResponseEntity.ok(String.valueOf(result));
    }

    @GetMapping(value = "/produit", produces = MediaType.TEXT_PLAIN_VALUE)
    public ResponseEntity<String> produit(@RequestParam("a") int a, @RequestParam("b") int b) {
        ResponseEntity<String> erreur = verifierLimite(a, b);
        if (erreur != null) return erreur;
        System.out.println("[calcul-service:" + port + "] produit " + a + "*" + b);
        int result = calculService.produit(a, b);
        return ResponseEntity.ok(String.valueOf(result));
    }

    @GetMapping(value = "/division", produces = MediaType.TEXT_PLAIN_VALUE)
    public ResponseEntity<String> division(@RequestParam("a") int a, @RequestParam("b") int b) {
        ResponseEntity<String> erreur = verifierLimite(a, b);
        if (erreur != null) return erreur;
        System.out.println("[calcul-service:" + port + "] division " + a + "/" + b);
        if (b == 0) {
            return ResponseEntity.badRequest().body("Erreur : division par 0 impossible");
        }
        double result = calculService.division(a, b);
        return ResponseEntity.ok(String.valueOf(result));
    }

    @GetMapping(value = "/produit/{a}/{b}", produces = MediaType.TEXT_PLAIN_VALUE)
    public ResponseEntity<String> produitChemin(@PathVariable("a") int a, @PathVariable("b") int b) {
        ResponseEntity<String> erreur = verifierLimite(a, b);
        if (erreur != null) return erreur;
        int result = calculService.produit(a, b);
        return ResponseEntity.ok(String.valueOf(result));
    }

    @GetMapping("/somme/detail")
    public ResponseEntity<Resultat> sommeDetail(@RequestParam("a") int a, @RequestParam("b") int b) {
        ResponseEntity<String> erreur = verifierLimite(a, b);
        if (erreur != null) {
            return ResponseEntity.badRequest().build();
        }
        return ResponseEntity.ok(new Resultat("somme", a, b, calculService.somme(a, b)));
    }

    @GetMapping("/division/detail")
    public ResponseEntity<Resultat> divisionDetail(@RequestParam("a") int a, @RequestParam("b") int b) {
        ResponseEntity<String> erreur = verifierLimite(a, b);
        if (erreur != null) {
            return ResponseEntity.badRequest().build();
        }
        if (b == 0) {
            return ResponseEntity.badRequest().build();
        }
        Resultat resultat = new Resultat("division", a, b, calculService.division(a, b));
        return ResponseEntity.ok(resultat);
    }

    @GetMapping("/{operateur}")
    public ResponseEntity<String> generique(@PathVariable("operateur") String operateur,
                                            @RequestParam("a") int a,
                                            @RequestParam("b") int b) {
        ResponseEntity<String> erreur = verifierLimite(a, b);
        if (erreur != null) return erreur;
        return switch (operateur) {
            case "somme" -> somme(a, b);
            case "soustraction" -> soustraction(a, b);
            case "produit" -> produit(a, b);
            case "division" -> division(a, b);
            default -> ResponseEntity.badRequest()
                    .body("Operateur inconnu : " + operateur);
        };
    }

    private ResponseEntity<String> verifierLimite(int a, int b) {
        if (Math.abs(a) > maxOperande || Math.abs(b) > maxOperande) {
            return ResponseEntity.badRequest()
                    .body("Erreur : operande hors limite (max " + maxOperande + ")");
        }
        return null;
    }

}