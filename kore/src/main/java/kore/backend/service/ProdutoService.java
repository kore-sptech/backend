package kore.backend.service;

import jakarta.transaction.Transactional;
import kore.backend.dto.produto.ProdutoDTO;
import kore.backend.exception.ProdutoComTransacoesException;
import kore.backend.exception.RecursoNaoEncontradoException;
import kore.backend.mapper.ProdutoMapper;
import kore.backend.model.Produto;
import kore.backend.repository.ProdutoRepository;
import kore.backend.repository.TransacaoRepository;
import kore.backend.service.policy.ProdutoPolicy;
import kore.backend.service.validation.CategoriaValidationService;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;
import java.io.IOException;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;

import java.util.List;

@Service
public class ProdutoService {
    private final ProdutoRepository produtoRepository;
    private final TransacaoRepository transacaoRepository;
    private final CategoriaValidationService categoriaValidationService;
    private final ProdutoPolicy produtoPolicy;
    private final S3StorageService s3StorageService;

    public ProdutoService(ProdutoRepository produtoRepository,
            TransacaoRepository transacaoRepository,
            CategoriaValidationService categoriaValidationService,
            ProdutoPolicy produtoPolicy,
            S3StorageService s3StorageService) {
        this.produtoRepository = produtoRepository;
        this.transacaoRepository = transacaoRepository;
        this.categoriaValidationService = categoriaValidationService;
        this.produtoPolicy = produtoPolicy;
        this.s3StorageService = s3StorageService;
    }

    @Transactional
    public Produto salvarProduto(ProdutoDTO produtoDTO, Long fkUsuario) {
        produtoPolicy.validarCadastro(produtoDTO, fkUsuario);
        Produto p = ProdutoMapper.fromDto(produtoDTO);
        p.setCategoria(categoriaValidationService.obterCategoria(produtoDTO.categoriaId()));
        p.setFkUsuario(fkUsuario);
        return produtoRepository.save(p);
    }

    @Transactional
    public Produto salvarImagem(Long produtoId, MultipartFile arquivo) {

        Produto produto = produtoRepository.findById(produtoId)
                .orElseThrow(() -> new RecursoNaoEncontradoException(
                        "Produto nao encontrado",
                        produtoId));

        try {

            String objectKey = s3StorageService.generateObjectKey(
                    produtoId,
                    arquivo.getOriginalFilename());

            String imagemPublica = s3StorageService.upload(objectKey, arquivo);

            String imagemAntiga = produto.getImagemKey();

            produto.setImagemKey(imagemPublica);

            Produto produtoAtualizado = produtoRepository.save(produto);

            if (imagemAntiga != null && !imagemAntiga.isBlank()) {
                s3StorageService.delete(imagemAntiga);
            }

            return produtoAtualizado;

        } catch (IOException e) {
            throw new RuntimeException(
                    "Erro ao enviar imagem para o S3",
                    e);
        }
    }

    public List<Produto> listarTodosProdutos(Long fkUsuario) {
        produtoPolicy.validarUsuario(fkUsuario);
        return produtoRepository.findAllByFkUsuario(fkUsuario);
    }

    public Page<Produto> listarTodosProdutos(Long fkUsuario, Pageable pageable) {
        produtoPolicy.validarUsuario(fkUsuario);
        return produtoRepository.findAllByFkUsuario(fkUsuario, pageable);
    }

    public Page<Produto> buscarProdutosPaginado(Long fkUsuario, String busca, Long categoriaId, Pageable pageable) {
        produtoPolicy.validarUsuario(fkUsuario);
        String termo = (busca == null || busca.isBlank()) ? null : busca.trim();
        return produtoRepository.buscarPaginado(fkUsuario, termo, categoriaId, pageable);
    }

    @Transactional
    public Produto atualizarProduto(Long fkUsuario, Long id, ProdutoDTO produtoDTO) {
        Produto p = produtoPolicy.validarProdutoDoUsuario(id, fkUsuario);
        p.setCategoria(categoriaValidationService.obterCategoriaDoUsuario(produtoDTO.categoriaId(), fkUsuario));
        p.atualizarProduto(
                produtoDTO.descricao(),
                produtoDTO.nome(),
                produtoDTO.qtdMinAlerta(),
                produtoDTO.tipo(),
                p.getCategoria());
        return produtoRepository.save(p);
    }

    @Transactional
    public void deletarProduto(Long fkUsuario, Long id) {
        Produto p = produtoPolicy.validarProdutoDoUsuario(id, fkUsuario);
        if (transacaoRepository.countByProduto_Id(id) > 0) {
            throw new ProdutoComTransacoesException(id);
        }
        produtoRepository.delete(p);
    }
}
