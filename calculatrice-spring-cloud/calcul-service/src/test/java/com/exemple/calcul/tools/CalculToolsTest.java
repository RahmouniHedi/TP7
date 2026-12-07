package com.exemple.calcul.tools;

import com.exemple.calcul.service.Calculatrice;
import org.junit.jupiter.api.Test;
import org.springframework.mock.env.MockEnvironment;
import org.springframework.test.util.ReflectionTestUtils;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class CalculToolsTest {

    private CalculTools createTools(int maxOperande) {
        MockEnvironment env = new MockEnvironment()
                .withProperty("calcul.max-operande", String.valueOf(maxOperande));
        CalculTools tools = new CalculTools(new Calculatrice(), env);
        ReflectionTestUtils.setField(tools, "port", 8081);
        return tools;
    }

    @Test
    void operationsReturnExpectedResults() {
        CalculTools tools = createTools(2000);
        assertEquals(10, tools.somme(8, 2));
        assertEquals(7, tools.soustraction(12, 5));
        assertEquals(42, tools.produit(6, 7));
        assertEquals(3.5, tools.division(7, 2));
    }

    @Test
    void divisionByZeroThrowsClearIllegalArgumentException() {
        CalculTools tools = createTools(2000);
        IllegalArgumentException ex = assertThrows(
                IllegalArgumentException.class,
                () -> tools.division(7, 0));
        assertTrue(ex.getMessage().contains("Division par 0 impossible"));
    }

    @Test
    void operandAboveLimitThrowsIllegalArgumentException() {
        CalculTools tools = createTools(2000);
        IllegalArgumentException ex = assertThrows(
                IllegalArgumentException.class,
                () -> tools.somme(3000, 1));
        assertTrue(ex.getMessage().contains("max 2000"));
    }
}
