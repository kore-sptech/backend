package kore.backend.repository;

import kore.backend.model.Produto;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface ProdutoRepository extends JpaRepository<Produto, Long> {
    List<Produto> findAllByFkUsuario(Long fkUsuario);
    Page<Produto> findAllByFkUsuario(Long fkUsuario, Pageable pageable);

    @Query("""
            SELECT p FROM Produto p
            WHERE p.fkUsuario = :fkUsuario
              AND (:busca IS NULL OR LOWER(p.nome) LIKE LOWER(CONCAT('%', :busca, '%')))
              AND (:categoriaId IS NULL OR p.categoria.id = :categoriaId)
            """)
    Page<Produto> buscarPaginado(
            @Param("fkUsuario") Long fkUsuario,
            @Param("busca") String busca,
            @Param("categoriaId") Long categoriaId,
            Pageable pageable);

    Optional<Produto> findByIdAndFkUsuario(Long id, Long fkUsuario);
}
