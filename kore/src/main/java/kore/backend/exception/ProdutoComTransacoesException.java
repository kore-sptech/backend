package kore.backend.exception;

public class ProdutoComTransacoesException extends RuntimeException {
    public ProdutoComTransacoesException(Long produtoId) {
        super("O produto " + produtoId + " possui transações financeiras vinculadas e não pode ser excluído para preservar o histórico.");
    }
}
