package kore.backend.model;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;

import jakarta.persistence.*;

import com.fasterxml.jackson.annotation.JsonIgnore;

import kore.backend.model.enums.CategoriaTransacao;
import kore.backend.model.enums.TipoTransacao;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

@Entity
@Table(name = "Transacao")
@NoArgsConstructor
@AllArgsConstructor
@Data
public class Transacao {

    @Id
    @GeneratedValue(strategy = GenerationType.SEQUENCE)
    @Column(name = "idTransacao")
    private Long id;

    private BigDecimal valor;

    private String nome;

    @Enumerated(EnumType.STRING)
    private TipoTransacao tipo;

    @Enumerated(EnumType.STRING)
    private CategoriaTransacao categoria;

    private LocalDateTime dataCriacao;

    @ManyToOne
    @JoinColumn(name = "idUsuario")
    @JsonIgnore
    private Usuario usuario;


    @ManyToOne
    @JoinColumn(name = "fk_produto")
    @JsonIgnore
    private Produto produto;

    @OneToOne
    @JoinColumn(name = "sessao_id")
    private Agendamento sessao;

    @PrePersist
    private void definirDataCriacao() {
        if (dataCriacao == null) {
            dataCriacao = LocalDateTime.now();
        }
    }

    @Override
    public String toString() {
        return "Transacao{" +
                "idd=" + id +
                ", valor=" + valor +
                ", nome='" + nome + '\'' +
                ", tipo=" + tipo +
                ", categoria=" + categoria +
                ", dataCriacao=" + dataCriacao +
                '}';
    }
}
