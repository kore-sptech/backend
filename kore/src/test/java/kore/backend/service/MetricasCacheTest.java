package kore.backend.service;

import kore.backend.config.cache.RedisCacheConfig;
import kore.backend.dto.AgendamentoRequestDTO;
import kore.backend.dto.MetricasDTO;
import kore.backend.dto.TransacaoDTO;
import kore.backend.messaging.NotificationOutboxService;
import kore.backend.model.Agendamento;
import kore.backend.model.Foto;
import kore.backend.model.Transacao;
import kore.backend.model.Usuario;
import kore.backend.model.enums.CategoriaTransacao;
import kore.backend.model.enums.FormaPagamento;
import kore.backend.model.enums.StatusAgendamento;
import kore.backend.model.enums.TipoTransacao;
import kore.backend.repository.AgendamentoRepository;
import kore.backend.repository.FotoRepository;
import kore.backend.repository.ItemRepository;
import kore.backend.repository.TransacaoRepository;
import kore.backend.service.cache.MetricasCacheService;
import kore.backend.service.policy.AgendamentoPolicy;
import kore.backend.service.validation.AgendamentoValidationService;
import kore.backend.service.validation.TransacaoValidationService;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.cache.Cache;
import org.springframework.cache.CacheManager;
import org.springframework.cache.annotation.CachingConfigurer;
import org.springframework.cache.annotation.EnableCaching;
import org.springframework.cache.concurrent.ConcurrentMapCacheManager;
import org.springframework.cache.interceptor.CacheErrorHandler;
import org.springframework.context.annotation.AnnotationConfigApplicationContext;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.data.redis.serializer.JacksonJsonRedisSerializer;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;

class MetricasCacheTest {

    private AnnotationConfigApplicationContext context;
    private TransacaoService transacaoService;
    private TransacaoRepository transacaoRepository;
    private AgendamentoRepository agendamentoRepository;
    private CacheManager cacheManager;

    @BeforeEach
    void setUp() {
        context = new AnnotationConfigApplicationContext(CacheTestConfig.class);
        transacaoService = context.getBean(TransacaoService.class);
        transacaoRepository = context.getBean(TransacaoRepository.class);
        agendamentoRepository = context.getBean(AgendamentoRepository.class);
        cacheManager = context.getBean(CacheManager.class);
    }

    @AfterEach
    void tearDown() {
        if (TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.clearSynchronization();
        }
        if (context != null) {
            context.close();
        }
    }

    @Test
    @DisplayName("Deve usar cache na segunda chamada de calcularMetricas e isolar chaves por usuário")
    void deveFazerCacheHitNaSegundaChamadaEGuardarPorUsuario() {
        Usuario u1 = usuario(1L);
        Usuario u2 = usuario(2L);

        stubMetricas(u1, BigDecimal.valueOf(1000.0), BigDecimal.valueOf(400.0), BigDecimal.valueOf(1200.0), BigDecimal.valueOf(800.0));
        stubMetricas(u2, BigDecimal.valueOf(500.0), BigDecimal.valueOf(100.0), BigDecimal.valueOf(600.0), BigDecimal.valueOf(300.0));

        MetricasDTO primeira = transacaoService.calcularMetricas(u1);
        MetricasDTO segunda = transacaoService.calcularMetricas(u1);
        MetricasDTO outroUsuario = transacaoService.calcularMetricas(u2);

        assertEquals(primeira, segunda);
        assertEquals(BigDecimal.valueOf(1000.0), primeira.totalEntradas());
        assertEquals(BigDecimal.valueOf(600.0), primeira.saldoAtual());
        assertEquals(BigDecimal.valueOf(1200.0), primeira.faturamentoBruto());
        assertEquals(BigDecimal.valueOf(800.0), primeira.previsaoProximoMes());

        assertEquals(BigDecimal.valueOf(500.0), outroUsuario.totalEntradas());
        assertEquals(BigDecimal.valueOf(600.0), outroUsuario.faturamentoBruto());

        // Para u1 foram 2 chamadas ao método, mas apenas 1 ida ao repositório (2 queries de ENTRADA: mês atual + anterior)
        verify(transacaoRepository, times(2))
                .sumValorByUsuarioAndTipoAndPeriodo(eq(u1), eq(TipoTransacao.ENTRADA), any(), any());
        verify(agendamentoRepository, times(1))
                .sumPrecoByUsuarioAndPeriodoExcluindoStatus(eq(u1), any(), any(), eq(StatusAgendamento.CANCELADO));
        verify(agendamentoRepository, times(1))
                .sumPrecoByUsuarioAndPeriodo(eq(u1), any(), any());
    }

    @Test
    @DisplayName("Deve invalidar cache apenas do usuário afetado ao criar, atualizar ou deletar transação")
    void deveInvalidarCacheAoMutarTransacao() {
        Usuario u1 = usuario(1L);
        Usuario u2 = usuario(2L);

        stubMetricas(u1, BigDecimal.valueOf(1000.0), BigDecimal.valueOf(200.0), BigDecimal.valueOf(900.0), BigDecimal.valueOf(500.0));
        stubMetricas(u2, BigDecimal.valueOf(300.0), BigDecimal.valueOf(50.0), BigDecimal.valueOf(400.0), BigDecimal.valueOf(100.0));

        // Popula cache para u1 e u2
        transacaoService.calcularMetricas(u1);
        transacaoService.calcularMetricas(u2);

        // 1) Criar transação para u1 invalida u1, mas mantém u2 em cache
        when(transacaoRepository.save(any(Transacao.class))).thenAnswer(inv -> inv.getArgument(0));
        TransacaoDTO dto = new TransacaoDTO(BigDecimal.valueOf(150.0), "Tinta preta", TipoTransacao.SAIDA, CategoriaTransacao.INSUMOS);
        transacaoService.criarTransacao(dto, u1);

        transacaoService.calcularMetricas(u1);
        transacaoService.calcularMetricas(u2);

        verify(agendamentoRepository, times(2)).sumPrecoByUsuarioAndPeriodo(eq(u1), any(), any());
        verify(agendamentoRepository, times(1)).sumPrecoByUsuarioAndPeriodo(eq(u2), any(), any());

        // 2) Atualizar transação de u1 invalida novamente u1
        Transacao existente = new Transacao();
        existente.setId(99L);
        existente.setUsuario(u1);
        when(transacaoRepository.findById(99L)).thenReturn(Optional.of(existente));

        transacaoService.atualizarTransacao(99L, dto);
        transacaoService.calcularMetricas(u1);
        verify(agendamentoRepository, times(3)).sumPrecoByUsuarioAndPeriodo(eq(u1), any(), any());

        // 3) Deletar transação de u1 invalida novamente u1
        transacaoService.deletarTransacao(99L);
        transacaoService.calcularMetricas(u1);
        verify(agendamentoRepository, times(4)).sumPrecoByUsuarioAndPeriodo(eq(u1), any(), any());
    }

    @Test
    @DisplayName("Deve serializar e desserializar MetricasDTO (record) com JacksonJsonRedisSerializer sem perda de tipos")
    void deveSerializarEDesserializarMetricasDtoComRecord() {
        JacksonJsonRedisSerializer<MetricasDTO> serializer = new JacksonJsonRedisSerializer<>(MetricasDTO.class);

        MetricasDTO original = new MetricasDTO(
                BigDecimal.valueOf(2500.50),
                BigDecimal.valueOf(700.25),
                BigDecimal.valueOf(1800.25),
                CategoriaTransacao.INSUMOS,
                List.of(
                        new MetricasDTO.GastoPorCategoria(CategoriaTransacao.INSUMOS, BigDecimal.valueOf(500.25), BigDecimal.valueOf(71.44)),
                        new MetricasDTO.GastoPorCategoria(CategoriaTransacao.MATERIAS, BigDecimal.valueOf(200.0), BigDecimal.valueOf(28.56))),
                BigDecimal.valueOf(2800.0),
                BigDecimal.valueOf(3200.0),
                BigDecimal.valueOf(25.0),
                new MetricasDTO.MetricasMesPassado(BigDecimal.valueOf(25.0), BigDecimal.valueOf(-10.5)));

        byte[] bytes = serializer.serialize(original);
        assertNotNull(bytes);

        String json = new String(bytes, StandardCharsets.UTF_8);
        assertFalse(json.contains("@class"), "JSON tipado não deve incluir @class");

        MetricasDTO desserializado = serializer.deserialize(bytes);
        assertEquals(original, desserializado);

        // Também valida caso com principalGasto == null e lista vazia
        MetricasDTO vazio = new MetricasDTO(
                BigDecimal.valueOf(0.0), BigDecimal.valueOf(0.0), BigDecimal.valueOf(0.0), null, List.of(), BigDecimal.valueOf(0.0), BigDecimal.valueOf(0.0), BigDecimal.valueOf(0.0), new MetricasDTO.MetricasMesPassado(BigDecimal.valueOf(0.0), BigDecimal.valueOf(0.0)));
        assertEquals(vazio, serializer.deserialize(serializer.serialize(vazio)));
    }

    @Test
    @DisplayName("Deve adiar evict para afterCommit quando houver transação ativa")
    void deveInvalidarSomenteAposCommitDaTransacao() {
        Cache cacheMock = mock(Cache.class);
        CacheManager cmMock = mock(CacheManager.class);
        when(cmMock.getCache(RedisCacheConfig.CACHE_METRICAS)).thenReturn(cacheMock);

        MetricasCacheService service = new MetricasCacheService(cmMock);
        TransactionSynchronizationManager.initSynchronization();

        service.invalidarPorUsuario(7L);

        // Antes do commit, não deve ter invalidado o cache
        verify(cacheMock, never()).evict(any());

        // Simula commit da transação
        for (TransactionSynchronization sync : TransactionSynchronizationManager.getSynchronizations()) {
            sync.afterCommit();
        }

        verify(cacheMock, times(1)).evict(service.chaveAtual(7L));
    }

    @Test
    @DisplayName("Deve fazer fallback transparente para o repositório quando o cache lançar erro de conexão")
    void deveFazerFallbackQuandoRedisFalhar() {
        try (AnnotationConfigApplicationContext failingContext =
                new AnnotationConfigApplicationContext(FailingCacheTestConfig.class)) {
            TransacaoService service = failingContext.getBean(TransacaoService.class);
            TransacaoRepository repo = failingContext.getBean(TransacaoRepository.class);
            AgendamentoRepository agRepo = failingContext.getBean(AgendamentoRepository.class);
            MetricasCacheService cacheService = failingContext.getBean(MetricasCacheService.class);

            Usuario u1 = usuario(10L);
            when(repo.sumValorByUsuarioAndTipoAndPeriodo(eq(u1), eq(TipoTransacao.ENTRADA), any(), any()))
                    .thenReturn(BigDecimal.valueOf(800.0));
            when(repo.sumValorByUsuarioAndTipoAndPeriodo(eq(u1), eq(TipoTransacao.SAIDA), any(), any()))
                    .thenReturn(BigDecimal.valueOf(200.0));
            when(repo.sumSaidaByCategoria(eq(u1), any(), any())).thenReturn(List.of());
            when(agRepo.sumPrecoByUsuarioAndPeriodoExcluindoStatus(eq(u1), any(), any(), eq(StatusAgendamento.CANCELADO)))
                    .thenReturn(BigDecimal.valueOf(900.0));
            when(agRepo.sumPrecoByUsuarioAndPeriodo(eq(u1), any(), any())).thenReturn(BigDecimal.valueOf(400.0));

            // Mesmo com o cache lançando exceção em get/put/evict, nenhuma exceção deve vazar
            MetricasDTO resultado = assertDoesNotThrow(() -> service.calcularMetricas(u1));
            assertEquals(BigDecimal.valueOf(800.0), resultado.totalEntradas());
            assertEquals(BigDecimal.valueOf(600.0), resultado.saldoAtual());

            assertDoesNotThrow(() -> cacheService.invalidarPorUsuario(10L));
        }
    }

    @Test
    @DisplayName("Deve invalidar cache de métricas nas mutações relevantes de AgendamentoService")
    void deveInvalidarCacheAoMutarAgendamento() {
        FotoRepository fotoRepo = mock(FotoRepository.class);
        AgendamentoRepository agRepo = mock(AgendamentoRepository.class);
        ItemRepository itemRepo = mock(ItemRepository.class);
        TransacaoRepository trRepo = mock(TransacaoRepository.class);
        AgendamentoValidationService valService = mock(AgendamentoValidationService.class);
        AgendamentoPolicy policy = mock(AgendamentoPolicy.class);
        NotificationOutboxService outbox = mock(NotificationOutboxService.class);
        S3StorageService s3 = mock(S3StorageService.class);
        MetricasCacheService cacheService = mock(MetricasCacheService.class);

        AgendamentoService agendamentoService = new AgendamentoService(
                agRepo, fotoRepo, itemRepo, trRepo, valService, policy, outbox, s3, cacheService);

        Usuario u = usuario(42L);
        Foto foto = new Foto("img.png", "img.png");
        foto.setId(1L);
        when(fotoRepo.findAllById(List.of(1L))).thenReturn(List.of(foto));
        when(agRepo.save(any(Agendamento.class))).thenAnswer(inv -> inv.getArgument(0));

        AgendamentoRequestDTO req = new AgendamentoRequestDTO();
        req.setCliente("Cliente Teste");
        req.setTelefone("11999999999");
        req.setFormaPagamento(FormaPagamento.PIX);
        req.setPreco(BigDecimal.valueOf(350.0));
        req.setInicio(LocalDateTime.now().plusDays(1));
        req.setFim(LocalDateTime.now().plusDays(1).plusHours(2));
        req.setReferencias(List.of(1L));

        // 1) Criar
        agendamentoService.criar(req, u);
        verify(cacheService, times(1)).invalidarPorUsuario(42L);

        // 2) Cancelar
        Agendamento existente = Agendamento.builder()
                .id(10L)
                .cliente("Cliente Teste")
                .usuario(u)
                .inicio(req.getInicio())
                .fim(req.getFim())
                .preco(BigDecimal.valueOf(350.0))
                .status(StatusAgendamento.PENDENTE)
                .build();
        when(agRepo.findById(10L)).thenReturn(Optional.of(existente));

        agendamentoService.cancelar(10L, u);
        verify(cacheService, times(2)).invalidarPorUsuario(42L);

        // 3) Confirmar NÃO deve invalidar (não altera o cálculo das métricas)
        agendamentoService.confirmar(10L, u);
        verify(cacheService, times(2)).invalidarPorUsuario(42L);

        // 4) Deletar
        when(fotoRepo.findAllByAgendamento(existente)).thenReturn(List.of());
        agendamentoService.deletar(10L);
        verify(cacheService, times(3)).invalidarPorUsuario(42L);
    }

    @Test
    void calculaPercentuaisComDivisaoDecimalPeriodica() {
        Usuario usuario = usuario(77L);
        stubMetricas(usuario, new BigDecimal("10.00"), new BigDecimal("3.00"), BigDecimal.ZERO, BigDecimal.ZERO);
        when(transacaoRepository.sumSaidaByCategoria(eq(usuario), any(), any()))
                .thenReturn(List.of(
                        new Object[] { CategoriaTransacao.INSUMOS, new BigDecimal("1.00") },
                        new Object[] { CategoriaTransacao.MATERIAS, new BigDecimal("2.00") }));

        MetricasDTO metricas = transacaoService.calcularMetricas(usuario);

        assertEquals(new BigDecimal("7.00"), metricas.saldoAtual());
        assertEquals(new BigDecimal("33.33"), metricas.gastosPorCategoria().get(0).percentual());
        assertEquals(new BigDecimal("66.67"), metricas.gastosPorCategoria().get(1).percentual());
    }

    private void stubMetricas(Usuario usuario, BigDecimal entradas, BigDecimal saidas, BigDecimal faturamento, BigDecimal previsao) {
        when(transacaoRepository.sumValorByUsuarioAndTipoAndPeriodo(
                eq(usuario), eq(TipoTransacao.ENTRADA), any(), any())).thenReturn(entradas);
        when(transacaoRepository.sumValorByUsuarioAndTipoAndPeriodo(
                eq(usuario), eq(TipoTransacao.SAIDA), any(), any())).thenReturn(saidas);
        when(transacaoRepository.sumSaidaByCategoria(eq(usuario), any(), any()))
                .thenReturn(List.<Object[]>of(new Object[] { CategoriaTransacao.INSUMOS, saidas }));
        when(agendamentoRepository.sumPrecoByUsuarioAndPeriodoExcluindoStatus(
                eq(usuario), any(), any(), eq(StatusAgendamento.CANCELADO))).thenReturn(faturamento);
        when(agendamentoRepository.sumPrecoByUsuarioAndPeriodo(
                eq(usuario), any(), any())).thenReturn(previsao);
    }

    private static Usuario usuario(Long id) {
        Usuario u = new Usuario();
        u.setId(id);
        u.setEmail("user" + id + "@kore.test");
        return u;
    }

    @Configuration
    @EnableCaching
    static class CacheTestConfig {
        @Bean
        public CacheManager cacheManager() {
            return new ConcurrentMapCacheManager(RedisCacheConfig.CACHE_METRICAS);
        }

        @Bean
        TransacaoRepository transacaoRepository() {
            return mock(TransacaoRepository.class);
        }

        @Bean
        AgendamentoRepository agendamentoRepository() {
            return mock(AgendamentoRepository.class);
        }

        @Bean
        TransacaoValidationService transacaoValidationService() {
            return mock(TransacaoValidationService.class);
        }

        @Bean("metricasCacheService")
        MetricasCacheService metricasCacheService(CacheManager cacheManager) {
            return new MetricasCacheService(cacheManager);
        }

        @Bean
        TransacaoService transacaoService(
                TransacaoRepository transacaoRepository,
                AgendamentoRepository agendamentoRepository,
                TransacaoValidationService transacaoValidationService,
                MetricasCacheService metricasCacheService) {
            return new TransacaoService(
                    transacaoRepository, agendamentoRepository, transacaoValidationService, metricasCacheService);
        }
    }

    @Configuration
    @EnableCaching
    static class FailingCacheTestConfig implements CachingConfigurer {
        @Bean
        @Override
        public CacheManager cacheManager() {
            Cache brokenCache = mock(Cache.class);
            when(brokenCache.getName()).thenReturn(RedisCacheConfig.CACHE_METRICAS);
            when(brokenCache.get(any())).thenThrow(new RuntimeException("Redis offline"));
            doThrow(new RuntimeException("Redis offline")).when(brokenCache).put(any(), any());
            doThrow(new RuntimeException("Redis offline")).when(brokenCache).evict(any());

            CacheManager cm = mock(CacheManager.class);
            when(cm.getCache(RedisCacheConfig.CACHE_METRICAS)).thenReturn(brokenCache);
            return cm;
        }

        @Override
        public CacheErrorHandler errorHandler() {
            return new RedisCacheConfig().errorHandler();
        }

        @Bean
        TransacaoRepository transacaoRepository() {
            return mock(TransacaoRepository.class);
        }

        @Bean
        AgendamentoRepository agendamentoRepository() {
            return mock(AgendamentoRepository.class);
        }

        @Bean
        TransacaoValidationService transacaoValidationService() {
            return mock(TransacaoValidationService.class);
        }

        @Bean("metricasCacheService")
        MetricasCacheService metricasCacheService(CacheManager cacheManager) {
            return new MetricasCacheService(cacheManager);
        }

        @Bean
        TransacaoService transacaoService(
                TransacaoRepository transacaoRepository,
                AgendamentoRepository agendamentoRepository,
                TransacaoValidationService transacaoValidationService,
                MetricasCacheService metricasCacheService) {
            return new TransacaoService(
                    transacaoRepository, agendamentoRepository, transacaoValidationService, metricasCacheService);
        }
    }
}
