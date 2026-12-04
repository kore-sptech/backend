package kore.backend.service.cache;

import kore.backend.config.cache.RedisCacheConfig;
import lombok.extern.slf4j.Slf4j;
import org.springframework.cache.Cache;
import org.springframework.cache.CacheManager;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import java.time.YearMonth;

@Slf4j
@Service("metricasCacheService")
public class MetricasCacheService {

    private final CacheManager cacheManager;

    public MetricasCacheService(CacheManager cacheManager) {
        this.cacheManager = cacheManager;
    }

    public String chaveAtual(Long usuarioId) {
        return usuarioId + ":" + YearMonth.now();
    }

    public void invalidarPorUsuario(Long usuarioId) {
        if (usuarioId == null) {
            return;
        }

        String chave = chaveAtual(usuarioId);
        Runnable evictSeguro = () -> {
            try {
                Cache cache = cacheManager.getCache(RedisCacheConfig.CACHE_METRICAS);
                if (cache != null) {
                    cache.evict(chave);
                }
            } catch (RuntimeException exception) {
                log.warn("Falha ao invalidar cache de métricas (chave={}); TTL atuará como fallback. Motivo: {}",
                        chave, exception.getMessage());
            }
        };

        if (TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override
                public void afterCommit() {
                    evictSeguro.run();
                }
            });
        } else {
            evictSeguro.run();
        }
    }
}
