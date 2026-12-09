package kore.backend.service;

import java.math.BigDecimal;
import java.util.List;
import java.util.function.Consumer;

import kore.backend.model.Transacao;
import kore.backend.service.policy.TransacaoPolicy;
import kore.backend.service.validation.DefaultTransacaoValidationService;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertThrows;

class TransacaoValorValidationTest {
    private final List<Consumer<Transacao>> validators = List.of(
            new TransacaoPolicy()::validarValor,
            new DefaultTransacaoValidationService()::validarValor);

    @Test
    void rejeitaValorAusente() {
        validators.forEach(validator -> assertThrows(IllegalArgumentException.class,
                () -> validator.accept(new Transacao())));
    }

    @Test
    void rejeitaZeroENegativos() {
        for (String value : List.of("0", "0.00", "-0.01", "-100.00")) {
            Transacao transacao = new Transacao();
            transacao.setValor(new BigDecimal(value));
            validators.forEach(validator -> assertThrows(IllegalArgumentException.class,
                    () -> validator.accept(transacao)));
        }
    }

    @Test
    void aceitaValoresPositivosInclusiveCentavos() {
        for (String value : List.of("0.01", "1", "100.00")) {
            Transacao transacao = new Transacao();
            transacao.setValor(new BigDecimal(value));
            validators.forEach(validator -> assertDoesNotThrow(() -> validator.accept(transacao)));
        }
    }
}
