package com.exemple.calcul.rpc;

import com.exemple.calcul.grpc.CalculGrpc;
import com.exemple.calcul.grpc.CalculReponse;
import com.exemple.calcul.grpc.CalculRequest;
import com.exemple.calcul.service.Calculatrice;
import io.grpc.stub.StreamObserver;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.env.Environment;
import org.springframework.grpc.server.service.GrpcService;

@GrpcService
public class CalculGrpcService extends CalculGrpc.CalculImplBase {

    private final Calculatrice calculService;
    private final Environment env;

    @Value("${server.port}")
    private int port;

    public CalculGrpcService(Calculatrice calculService, Environment env) {
        this.calculService = calculService;
        this.env = env;
    }

    private void verifierLimite(int a, int b) {
        int max = env.getProperty("calcul.max-operande", Integer.class, Integer.MAX_VALUE);
        if (Math.abs(a) > max || Math.abs(b) > max) {
            throw new IllegalArgumentException("operande hors limite (max " + max + ")");
        }
    }

    @Override
    public void calculer(CalculRequest request, StreamObserver<CalculReponse> responseObserver) {
        String op = request.getOperateur();
        int a = request.getA();
        int b = request.getB();

        verifierLimite(a, b);
        System.out.println("[calcul-service:" + port + "] gRPC " + op + " " + a + "," + b);

        double resultat = switch (op) {
            case "somme" -> calculService.somme(a, b);
            case "soustraction" -> calculService.soustraction(a, b);
            case "produit" -> calculService.produit(a, b);
            case "division" -> calculService.division(a, b);
            default -> throw new IllegalArgumentException("Operateur inconnu : " + op);
        };

        CalculReponse reponse = CalculReponse.newBuilder()
                .setOperateur(op)
                .setA(a)
                .setB(b)
                .setResultat(resultat)
                .setPort(port)
                .build();

        responseObserver.onNext(reponse);
        responseObserver.onCompleted();
    }

    @Override
    public void table(CalculRequest request, StreamObserver<CalculReponse> responseObserver) {
        int a = request.getA();
        for (int i = 1; i <= request.getB(); i++) {
            responseObserver.onNext(CalculReponse.newBuilder()
                    .setOperateur("produit")
                    .setA(a)
                    .setB(i)
                    .setResultat(calculService.produit(a, i))
                    .setPort(port)
                    .build());
            try {
                Thread.sleep(500);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
        }
        responseObserver.onCompleted();
    }
}
