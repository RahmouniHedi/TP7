package com.exemple.historique.client;

import com.exemple.calcul.grpc.CalculGrpc;
import com.exemple.calcul.grpc.CalculReponse;
import com.exemple.calcul.grpc.CalculRequest;
import io.grpc.ManagedChannel;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;
import org.springframework.cloud.client.ServiceInstance;
import org.springframework.cloud.client.discovery.DiscoveryClient;
import org.springframework.grpc.client.GrpcChannelFactory;
import org.springframework.stereotype.Service;

@Service
public class CalculGrpcClient {

    private static final String SERVICE = "calcul-service";

    private final DiscoveryClient discoveryClient;
    private final GrpcChannelFactory channelFactory;
    private final Map<String, ManagedChannel> canaux = new ConcurrentHashMap<>();
    private final AtomicInteger compteur = new AtomicInteger();

    public CalculGrpcClient(DiscoveryClient discoveryClient, GrpcChannelFactory channelFactory) {
        this.discoveryClient = discoveryClient;
        this.channelFactory = channelFactory;
    }

    public CalculReponse calculer(String operateur, int a, int b) {
        List<ServiceInstance> instances = discoveryClient.getInstances(SERVICE);
        if (instances.isEmpty()) {
            throw new IllegalStateException("Aucune instance de " + SERVICE + " dans l'annuaire");
        }

        ServiceInstance instance = instances.get(
                Math.floorMod(compteur.getAndIncrement(), instances.size()));

        String portGrpc = instance.getMetadata().getOrDefault("grpc.port", "9090");
        String adresse = instance.getHost() + ":" + portGrpc;

        ManagedChannel canal = canaux.computeIfAbsent(adresse, channelFactory::createChannel);

        CalculRequest requete = CalculRequest.newBuilder()
                .setOperateur(operateur)
                .setA(a)
                .setB(b)
                .build();

        System.out.println("[historique-service] gRPC -> " + adresse + " : " + operateur);
        return CalculGrpc.newBlockingStub(canal).calculer(requete);
    }
}
