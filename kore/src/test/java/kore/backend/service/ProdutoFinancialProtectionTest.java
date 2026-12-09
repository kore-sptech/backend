package kore.backend.service;

import kore.backend.exception.ProdutoComTransacoesException;
import kore.backend.model.Produto;
import kore.backend.repository.ProdutoRepository;
import kore.backend.repository.TransacaoRepository;
import kore.backend.service.policy.ProdutoPolicy;
import kore.backend.service.validation.CategoriaValidationService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class ProdutoFinancialProtectionTest {

    private static final Long PRODUTO_ID = 42L;
    private static final Long USUARIO_ID = 8L;

    private ProdutoRepository produtoRepository;
    private TransacaoRepository transacaoRepository;
    private ProdutoPolicy produtoPolicy;
    private ProdutoService produtoService;
    private Produto produto;

    @BeforeEach
    void setUp() {
        produtoRepository = mock(ProdutoRepository.class);
        transacaoRepository = mock(TransacaoRepository.class);
        produtoPolicy = mock(ProdutoPolicy.class);
        produtoService = new ProdutoService(
                produtoRepository,
                transacaoRepository,
                mock(CategoriaValidationService.class),
                produtoPolicy,
                mock(S3StorageService.class));
        produto = new Produto();
        produto.setId(PRODUTO_ID);
        when(produtoPolicy.validarProdutoDoUsuario(PRODUTO_ID, USUARIO_ID)).thenReturn(produto);
    }

    @Test
    void preservesFinancialHistoryByRejectingProductDeletionWhenTransactionsExist() {
        when(transacaoRepository.countByProduto_Id(PRODUTO_ID)).thenReturn(1L);

        assertThrows(ProdutoComTransacoesException.class,
                () -> produtoService.deletarProduto(USUARIO_ID, PRODUTO_ID));

        verify(produtoRepository, never()).delete(produto);
    }

    @Test
    void allowsProductDeletionWhenNoFinancialTransactionsAreLinked() {
        when(transacaoRepository.countByProduto_Id(PRODUTO_ID)).thenReturn(0L);

        produtoService.deletarProduto(USUARIO_ID, PRODUTO_ID);

        verify(produtoRepository).delete(produto);
    }
}
