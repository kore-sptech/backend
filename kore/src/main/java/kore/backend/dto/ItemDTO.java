package kore.backend.dto;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import io.swagger.v3.oas.annotations.media.Schema;

public record ItemDTO(
        LocalDateTime dataEntrada,
        Boolean seAtivo,
        @Schema(description = "Valor pago por unidade; obrigatório e maior que zero quando novoItem=true")
        BigDecimal valorUnitario,
        LocalDateTime dataValidade,
        @Schema(description = "Indica se esta entrada é uma compra e deve gerar uma despesa no financeiro")
        Boolean novoItem
) {
}
