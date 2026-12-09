package kore.backend.repository;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import kore.backend.model.Agendamento;
import kore.backend.model.Usuario;
import kore.backend.model.enums.StatusAgendamento;

public interface AgendamentoRepository extends JpaRepository<Agendamento, Long> {

        List<Agendamento> findByInicioGreaterThanEqualAndInicioLessThanOrderByInicioDesc(
                        LocalDateTime inicioInclusivo,
                        LocalDateTime fimExclusivo);

        boolean existsByInicioLessThanAndFimGreaterThanAndUsuario(
                        LocalDateTime fimExclusivo,
                        LocalDateTime inicioExclusivo,
                        Usuario usuario);

        boolean existsByInicioLessThanAndFimGreaterThan(
                        LocalDateTime fimExclusivo,
                        LocalDateTime inicioExclusivo);

        List<Agendamento> findByInicioBetweenAndStatus(
                        LocalDateTime inicio,
                        LocalDateTime fim,
                        StatusAgendamento statusAgendamento);

        List<Agendamento> findByInicioBetweenAndStatusNot(
                        LocalDateTime inicio,
                        LocalDateTime fim,
                        StatusAgendamento statusAgendamento);

        List<Agendamento> findByInicioBetweenAndUsuario(
                        LocalDateTime inicio,
                        LocalDateTime fim,
                        Usuario usuario);

        List<Agendamento> findByInicioBetween(
                        LocalDateTime inicio,
                        LocalDateTime fim);

        @Query("select a from Agendamento a left join fetch a.referencias where a.id = :id")
        Optional<Agendamento> findByIdWithReferencias(@Param("id") Long id);

        List<Agendamento> findByUsuarioAndFimAfterAndStatusNotOrderByInicioAsc(
                        Usuario usuario,
                        LocalDateTime referencia,
                        StatusAgendamento status);

        @Query("SELECT COALESCE(SUM(a.preco), 0) FROM Agendamento a " +
                        "WHERE a.usuario = :usuario AND a.inicio >= :inicio AND a.inicio < :fim " +
                        "AND a.status <> :statusExcluido")
        BigDecimal sumPrecoByUsuarioAndPeriodoExcluindoStatus(
                        @Param("usuario") Usuario usuario,
                        @Param("inicio") LocalDateTime inicio,
                        @Param("fim") LocalDateTime fim,
                        @Param("statusExcluido") StatusAgendamento statusExcluido);

        @Query("SELECT COALESCE(SUM(a.preco), 0) FROM Agendamento a " +
                        "WHERE a.usuario = :usuario AND a.inicio >= :inicio AND a.inicio < :fim")
        BigDecimal sumPrecoByUsuarioAndPeriodo(
                        @Param("usuario") Usuario usuario,
                        @Param("inicio") LocalDateTime inicio,
                        @Param("fim") LocalDateTime fim);
}
