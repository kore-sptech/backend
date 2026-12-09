package kore.backend.controller;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import kore.backend.dto.produto.ProdutoDTO;
import kore.backend.model.Produto;
import kore.backend.service.ProdutoService;
import org.springframework.dao.DataAccessException;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.web.PageableDefault;

import java.util.List;

@RestController
@RequestMapping("/produtos")
//@CrossOrigin(origins = "*", allowedHeaders = "*")
@Tag(name = "Produto", description = "Operações relacionadas ao CRUD do Produto")
public class ProdutoController {
    private final ProdutoService produtoService;

    public ProdutoController(ProdutoService produtoService) {
        this.produtoService = produtoService;
    }

    @Operation(summary = "Cadastro de produto", description = "Cadastra um novo produto")
    @ApiResponses(value = {
            @ApiResponse(responseCode = "201", description = "Produto cadastrado com sucesso"),
            @ApiResponse(responseCode = "400", description = "Dados inválidos")
    })
    @PostMapping("/{fkUsuario}")
    public ResponseEntity<Produto> cadastrar(
            @Valid @RequestBody ProdutoDTO produtoDTO,
            @PathVariable Long fkUsuario) {
        Produto p = produtoService.salvarProduto(produtoDTO, fkUsuario);
        return ResponseEntity.status(HttpStatus.CREATED).body(p);
    }

    @Operation(summary = "Listagem de produtos", description = "Lista todos os produtos do usuário")
    @ApiResponses(value = {
            @ApiResponse(responseCode = "200", description = "Produtos listados com sucesso"),
            @ApiResponse(responseCode = "204", description = "Sem produtos cadastrados para listar"),
            @ApiResponse(responseCode = "503", description = "Erro ao acessar o banco")
    })
    @GetMapping("/{fkUsuario}")
    public ResponseEntity<List<Produto>> listarProdutos(
            @PathVariable Long fkUsuario
    ) {
        try {
            List<Produto> p = produtoService.listarTodosProdutos(fkUsuario);
            if (p.isEmpty()) {
                return ResponseEntity.noContent().build();
            }
            return ResponseEntity.ok().body(p);
        } catch (Exception e) {
            if (e instanceof DataAccessException) {
                return ResponseEntity.status(HttpStatus.SERVICE_UNAVAILABLE).build();
            }
            return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR).build();
        }
    }

    @Operation(summary = "Listagem paginada de produtos", description = "Lista os produtos do usuário por página")
    @ApiResponses(value = {
            @ApiResponse(responseCode = "200", description = "Página de produtos retornada com sucesso"),
            @ApiResponse(responseCode = "503", description = "Erro ao acessar o banco")
    })
    @GetMapping("/{fkUsuario}/paginado")
    public ResponseEntity<Page<Produto>> listarProdutosPaginado(
            @PathVariable Long fkUsuario,
            @RequestParam(required = false) String busca,
            @RequestParam(required = false) Long categoriaId,
            @PageableDefault(size = 10, sort = { "nome", "id" }, direction = Sort.Direction.ASC) Pageable pageable
    ) {
        try {
            return ResponseEntity.ok(
                    produtoService.buscarProdutosPaginado(fkUsuario, busca, categoriaId, pageable));
        } catch (Exception e) {
            if (e instanceof DataAccessException) {
                return ResponseEntity.status(HttpStatus.SERVICE_UNAVAILABLE).build();
            }
            return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR).build();
        }
    }

    @Operation(summary = "Atualização de produto", description = "Atualiza o produto do usuário")
    @ApiResponses(value = {
            @ApiResponse(responseCode = "200", description = "Produto atualizado com sucesso"),
            @ApiResponse(responseCode = "400", description = "Dados inválidos"),
            @ApiResponse(responseCode = "503", description = "Erro ao acessar o banco")
    })
    @PutMapping("/{fkUsuario}/{id}")
    public ResponseEntity<Produto> atualizarProduto(
            @PathVariable Long fkUsuario,
            @PathVariable Long id,
            @Valid @RequestBody ProdutoDTO produtoDTO) {
        try {
            // O serviço precisará ser atualizado para validar/receber o fkUsuario
            Produto p = produtoService.atualizarProduto(fkUsuario, id, produtoDTO);
            return ResponseEntity.ok(p);
        } catch (Exception e) {
            if (e instanceof DataAccessException)
                return ResponseEntity.status(HttpStatus.SERVICE_UNAVAILABLE).build();
            return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR).build();
        }
    }

    @Operation(summary = "Remoção de produto", description = "Remove o produto do usuário somente se não houver transações financeiras vinculadas")
    @ApiResponses(value = {
            @ApiResponse(responseCode = "204", description = "Produto removido com sucesso"),
            @ApiResponse(responseCode = "404", description = "Produto não encontrado para este usuário"),
            @ApiResponse(responseCode = "409", description = "Produto possui transações financeiras; o histórico será preservado"),
            @ApiResponse(responseCode = "503", description = "Erro ao acessar o banco")
    })
    @DeleteMapping("/{fkUsuario}/{id}")
    public ResponseEntity<Void> deletarProduto(
            @PathVariable Long fkUsuario,
            @PathVariable Long id) {
        try {
            produtoService.deletarProduto(fkUsuario, id);
            return ResponseEntity.noContent().build();
        } catch (DataAccessException e) {
            return ResponseEntity.status(HttpStatus.SERVICE_UNAVAILABLE).build();
        }
    }

    @Operation(summary = "Upload de imagem do produto", description = "Adiciona ou substitui a imagem do produto"
    )
    @ApiResponses(value = {
            @ApiResponse(responseCode = "200", description = "Imagem enviada com sucesso"),
            @ApiResponse(responseCode = "400", description = "Imagem inválida"),
            @ApiResponse(responseCode = "404", description = "Produto não encontrado")
    })
    @PostMapping(value = "/{id}/imagem", consumes = "multipart/form-data")
    public ResponseEntity<Produto> adicionarImagem(
            @PathVariable Long id,
            @RequestParam("imagem") MultipartFile imagem
    ) {
        Produto produto = produtoService.salvarImagem(id, imagem);
        return ResponseEntity.ok(produto);
    }
}