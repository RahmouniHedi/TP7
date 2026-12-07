package com.exemple.historique.tools;

import com.exemple.calcul.grpc.CalculReponse;
import com.exemple.historique.client.CalculGrpcClient;
import com.exemple.historique.service.OperationService;
import io.grpc.Status;
import io.grpc.StatusRuntimeException;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

class HistoriqueToolsTest {

    @Test
    void enregistrerListerAndLireWorkTogether() {
        OperationService service = new OperationService();
        CalculGrpcClient grpcClient = Mockito.mock(CalculGrpcClient.class);
        when(grpcClient.calculer("somme", 8, 2))
                .thenReturn(CalculReponse.newBuilder().setResultat(10.0).build());

        HistoriqueTools tools = new HistoriqueTools(service, grpcClient);

        assertEquals("L'historique est vide.", tools.listerOperations());

        String created = tools.enregistrerOperation("somme", 8, 2);
        assertTrue(created.contains("Operation n°1"));
        assertTrue(created.contains("10.0"));

        String list = tools.listerOperations();
        assertTrue(list.contains("n°1 : somme de 8 et 2 = 10.0"));

        String read = tools.lireOperation(1);
        assertTrue(read.contains("Operation n°1"));
        assertTrue(tools.lireOperation(99).contains("Aucune operation ne porte le numero 99"));
    }

    @Test
    void unknownOperatorReturnsClearFailureWithoutGrpcCall() {
        OperationService service = new OperationService();
        CalculGrpcClient grpcClient = Mockito.mock(CalculGrpcClient.class);
        HistoriqueTools tools = new HistoriqueTools(service, grpcClient);

        String result = tools.enregistrerOperation("racine", 9, 0);
        assertEquals("Echec : operateur inconnu : racine", result);
        verifyNoInteractions(grpcClient);
    }

    @Test
    void grpcInvalidArgumentIsFormattedForLlm() {
        OperationService service = new OperationService();
        CalculGrpcClient grpcClient = Mockito.mock(CalculGrpcClient.class);
        when(grpcClient.calculer("division", 7, 0))
                .thenThrow(new StatusRuntimeException(
                        Status.INVALID_ARGUMENT.withDescription("Erreur : Division par 0 impossible")));

        HistoriqueTools tools = new HistoriqueTools(service, grpcClient);

        String result = tools.enregistrerOperation("division", 7, 0);
        assertTrue(result.contains("Echec de l'enregistrement"));
        assertTrue(result.contains("Division par 0 impossible"));
    }
}
