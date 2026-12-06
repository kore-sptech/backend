# Plano de Implementação e Guia Didático: Cache Redis em `GET /transacoes/metricas`

## Objetivo

Reduzir a latência e a carga no MySQL no principal gargalo de leitura analítica do backend (`GET /transacoes/metricas`), aplicando cache com Redis de forma cirúrgica — sem *overengineering* nas demais rotas do sistema.

---

## 1. Análise de Gargalos e Escopo (Por que apenas `GET /transacoes/metricas`?)

| Endpoint | Decisão | Justificativa |
|---|---|---|
| `GET /transacoes/metricas` | **Implementar Redis** | Executa 7 queries agregadas (`SUM`, `GROUP BY`) em 2 tabelas (`Transacao` e `Agendamento`) cobrindo 3 janelas mensais. Perfil clássico de dashboard (alta leitura, baixa escrita) com retorno em DTO imutável (`MetricasDTO`). |
| `GET /transacoes` | Não cachear | Paginado com filtros livres (`tipo`, `dataCriacao`, `busca` via `LIKE`) → explosão de chaves e baixo *hit rate*. |
| `GET /agendamentos` / `/proximo-disponivel` | Não cachear | Alta cardinalidade de datas, dependência de `LocalDateTime.now()` e alta frequência de mutação de status. |
| `GET /estoque/{id}` / `/estoque/agendamento/{id}` | Não cachear | Alta taxa de escrita e necessidade de consistência forte para alertas de estoque mínimo. |
| `GET /notificacoes` / `/notificacoes/resumo` | Não cachear | Fluxo em tempo real (SSE + RabbitMQ); `/resumo` deve ser otimizado via `GROUP BY` no SQL. |
| `GET /produtos/{fkUsuario}` / `GET /categorias/{fkUsuario}` | Fora do escopo inicial | Hoje retornam entidades JPA com coleções filhas (`itens`); só vale cachear após migração para DTOs enxutos. |
| `GET /transacoes/categorias`, `GET /usuarios/{id}`, `GET /sse/stream` | Não cachear | Lista estática em memória, busca trivial por PK e stream persistente, respectivamente. |

---

## 2. Como Funciona na Prática (Arquitetura)

### Padrão **Cache-Aside (Lazy Loading)**

```mermaid
sequenceDiagram
    participant C as Cliente (Front-end)
    participant API as Kore Backend (TransacaoService)
    participant R as Redis (Cache)
    participant DB as MySQL (kore_db)

    Note over C,DB: 1. Leitura (GET /transacoes/metricas)
    C->>API: GET /transacoes/metricas (JWT)
    API->>R: GET kore:metricas:{usuarioId}:{yyyy-MM}
    alt Cache HIT (dado encontrado)
        R-->>API: MetricasDTO (JSON)
        API-->>C: 200 OK (~1-3 ms, 0 queries de métrica)
    else Cache MISS (não existe ou expirou)
        R-->>API: null
        API->>DB: Executa queries agregadas (SUM / GROUP BY)
        DB-->>API: Resultados
        API->>R: SET kore:metricas:{usuarioId}:{yyyy-MM} (TTL 10 min)
        API-->>C: 200 OK
    end

    Note over C,DB: 2. Escrita (Nova transação ou agendamento)
    C->>API: POST /transacoes
    API->>DB: INSERT Transacao + COMMIT
    API->>R: DEL kore:metricas:{usuarioId}:{yyyy-MM} (após COMMIT)
    API-->>C: 200 OK
```

### As 5 decisões técnicas principais

1. **Chave determinística com ano-mês (`kore:metricas:{usuarioId}:{yyyy-MM}`)**
   - Como `calcularMetricas` usa `LocalDate.now()`, incluir `yyyy-MM` evita retornar dados do mês anterior na virada do mês.
   - Cada usuário possui no máximo **1 chave ativa**, tornando a invalidação sempre um único `DEL` em `O(1)` (sem `KEYS *` ou `SCAN` em runtime).

2. **Serialização JSON tipada para Java `record` (`JacksonJsonRedisSerializer<>(MetricasDTO.class)`)**
   - [MetricasDTO.java](../../kore/src/main/java/kore/backend/dto/MetricasDTO.java) é um `record` Java com sub-records (`MetricasMesPassado`, `GastoPorCategoria`).
   - Usar o serializer tipado do Spring Data Redis 4.x (Jackson 3) gera JSON limpo (sem metadados `@class`), legível no `redis-cli` e imune a falhas de tipagem polimórfica (`ClassCastException` com `LinkedHashMap`) comuns em `record`s.

3. **Invalidação segura somente após o `COMMIT` (`TransactionSynchronization#afterCommit`)**
   - Evita a *race condition* onde uma requisição simultânea lê dados ainda não commitados no MySQL e repopula o Redis com valor obsoleto.
   - Se a transação sofrer *rollback*, o cache não é invalidado desnecessariamente.

4. **Serviço centralizado de cache ([MetricasCacheService.java](../../kore/src/main/java/kore/backend/service/cache/MetricasCacheService.java))**
   - Métodos como `atualizarTransacao(Long id, ...)`, `deletarTransacao(Long id)` e `AgendamentoService.deletar(Long id)` não recebem `Usuario` como parâmetro — o `usuarioId` só é descoberto após carregar a entidade.
   - Centralizar geração de chave e invalidação em `MetricasCacheService` elimina expressões SpEL frágeis espalhadas em múltiplos services.

5. **Resiliência / Graceful Degradation (`CacheErrorHandler`)**
   - O Redis é um acelerador e **nunca** deve se tornar ponto único de falha.
   - Em [RedisCacheConfig.java](../../kore/src/main/java/kore/backend/config/cache/RedisCacheConfig.java), o `CacheErrorHandler` captura falhas de conexão (`get`, `put`, `evict`, `clear`), registra `WARN` e delega a consulta diretamente ao MySQL. O `MetricasCacheService` também encapsula `evict` em `try/catch` para não falhar escritas caso o Redis esteja offline.

---

## 3. Detalhamento da Implementação

### 3.1 Otimização prévia do cálculo no cache miss
- [AgendamentoRepository.java](../../kore/src/main/java/kore/backend/repository/AgendamentoRepository.java): adicionadas queries `SUM(a.preco)` agregadas no banco (`sumPrecoByUsuarioAndPeriodoExcluindoStatus` e `sumPrecoByUsuarioAndPeriodo`), substituindo carregamentos de listas de entidades em memória e corrigindo o filtro multi-tenant por `usuario` em `previsaoProximoMes`.

### 3.2 Infraestrutura Docker
- [docker-compose.yml](../../docker-compose.yml) e [docker-compose.dev.yml](../../docker-compose.dev.yml):
  - Serviço `redis:7-alpine` com `--maxmemory 128mb --maxmemory-policy allkeys-lru --save "" --appendonly no` (cache efêmero em RAM, sem persistência em disco).
  - Healthcheck via `redis-cli ping` e `depends_on` no serviço `backend`.
  - Porta `127.0.0.1:6379:6379` exposta apenas em desenvolvimento (`docker-compose.dev.yml`).

### 3.3 Dependências e propriedades
- [pom.xml](../../kore/pom.xml): adicionados `spring-boot-starter-cache` e `spring-boot-starter-data-redis`.
- [application.properties](../../kore/src/main/resources/application.properties):
  ```properties
  spring.cache.type=redis
  spring.data.redis.host=${REDIS_HOST:localhost}
  spring.data.redis.port=${REDIS_PORT:6379}
  spring.data.redis.timeout=2s
  app.cache.metricas-ttl-minutes=${CACHE_METRICAS_TTL_MINUTES:10}
  ```

### 3.4 Mapa de Leitura e Invalidação

- **Leitura em cache:** `TransacaoService.calcularMetricas(Usuario)` anotado com `@Cacheable(cacheNames = RedisCacheConfig.CACHE_METRICAS, key = "@metricasCacheService.chaveAtual(#usuario.id)", condition = "#usuario != null && #usuario.id != null")`.
- **Invalidação ativa (`metricasCacheService.invalidarPorUsuario(usuarioId)`):**

| Serviço | Método | Motivo |
|---|---|---|
| [TransacaoService.java](../../kore/src/main/java/kore/backend/service/TransacaoService.java) | `criarTransacao(dto, usuario)` | Altera entradas/saídas/gastos por categoria |
| [TransacaoService.java](../../kore/src/main/java/kore/backend/service/TransacaoService.java) | `criarTransacao(dto, usuario, agendamentoId)` | Altera entradas/saídas/gastos por categoria |
| [TransacaoService.java](../../kore/src/main/java/kore/backend/service/TransacaoService.java) | `criarTransacaoDeEstoque(...)` | Cria saída de `MATERIAS` (acionado pelo `ItemService`) |
| [TransacaoService.java](../../kore/src/main/java/kore/backend/service/TransacaoService.java) | `atualizarTransacao(id, dto)` | Altera valor, tipo ou categoria |
| [TransacaoService.java](../../kore/src/main/java/kore/backend/service/TransacaoService.java) | `deletarTransacao(id)` | Remove entrada/saída |
| [AgendamentoService.java](../../kore/src/main/java/kore/backend/service/AgendamentoService.java) | `criar(request, usuario)` | Altera `faturamentoBruto` ou `previsaoProximoMes` |
| [AgendamentoService.java](../../kore/src/main/java/kore/backend/service/AgendamentoService.java) | `atualizar(id, dto, usuario)` | Pode alterar `preco` ou `inicio` |
| [AgendamentoService.java](../../kore/src/main/java/kore/backend/service/AgendamentoService.java) | `cancelar(agendamentoId, usuario)` | Retira agendamento do `faturamentoBruto` |
| [AgendamentoService.java](../../kore/src/main/java/kore/backend/service/AgendamentoService.java) | `deletar(id)` | Remove agendamento |

> `confirmar` e `confirmarPagamento` não invalidam o cache porque não alteram preço, data nem o filtro `!CANCELADO` das métricas.

---

## 4. Verificação e Testes

### Testes automatizados
- [MetricasCacheTest.java](../../kore/src/test/java/kore/backend/service/MetricasCacheTest.java):
  - Cache HIT na segunda chamada e isolamento de chaves por usuário.
  - Invalidação seletiva nas mutações de `TransacaoService` e `AgendamentoService`.
  - Round-trip JSON do `record` `MetricasDTO` (incluindo campos `null`) com `JacksonJsonRedisSerializer`.
  - Adiamento do `evict` até `afterCommit` quando há transação ativa.
  - Fallback transparente quando o cache lança erro de conexão.

### Validação manual no Docker (dev)
```bash
# 1. Subir ambiente de desenvolvimento
docker compose -f docker-compose.dev.yml up --build

# 2. Chamar GET /transacoes/metricas (autenticado) e inspecionar o Redis
docker compose -f docker-compose.dev.yml exec redis redis-cli KEYS "kore:metricas:*"
docker compose -f docker-compose.dev.yml exec redis redis-cli GET "kore:metricas:<usuarioId>:<yyyy-MM>"
docker compose -f docker-compose.dev.yml exec redis redis-cli TTL "kore:metricas:<usuarioId>:<yyyy-MM>"

# 3. Validar fallback parando o Redis e chamando GET /transacoes/metricas (deve retornar 200 OK)
docker compose -f docker-compose.dev.yml stop redis
docker compose -f docker-compose.dev.yml start redis
```
