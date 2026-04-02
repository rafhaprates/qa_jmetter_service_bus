# JMeter + Azure Service Bus — Teste de Rota GET

Projeto de teste de performance e carga utilizando **Apache JMeter** integrado ao **Azure Service Bus**, cobrindo o fluxo completo: publicação de mensagem na fila → disparo de rota GET → validação de resposta.

---

## Sumário

- [Visão Geral](#visão-geral)
- [Arquitetura do Projeto](#arquitetura-do-projeto)
- [Pré-requisitos](#pré-requisitos)
- [Estrutura de Diretórios](#estrutura-de-diretórios)
- [Configuração do Ambiente](#configuração-do-ambiente)
- [Estrutura do Test Plan](#estrutura-do-test-plan)
- [Scripts Groovy](#scripts-groovy)
- [Executando os Testes](#executando-os-testes)
- [Analisando Resultados](#analisando-resultados)
- [Boas Práticas de QE](#boas-práticas-de-qe)
- [Troubleshooting](#troubleshooting)

---

## Visão Geral

Este projeto valida o comportamento e a performance de uma API REST (rota GET simples) que depende de mensagens processadas via Azure Service Bus. O JMeter atua como produtor (publica mensagens) e como cliente HTTP (dispara e valida a rota GET), permitindo medir latência, throughput e taxa de erros sob carga.

**Fluxo principal:**

```
JMeter Thread Group
  └─► JSR223 Sampler (Groovy) ──► Azure Service Bus (Queue/Topic)
  └─► HTTP Request Sampler    ──► API GET /rota-alvo
  └─► Assertions + Listeners  ──► Relatórios de resultado
```

---

## Arquitetura do Projeto

```
┌─────────────────────────────────────────────────┐
│              JMeter — Test Plan                 │
│  Thread Group · Samplers · Assertions           │
│                                                 │
│  ┌─────────────┐  ┌───────────────┐  ┌───────┐ │
│  │Thread Group │─►│JSR223 Sampler │─►│ HTTP  │ │
│  │Usuários /   │  │Publica msg no │  │Request│ │
│  │Ramp-up      │  │Service Bus    │  │GET    │ │
│  └─────────────┘  └───────────────┘  └───────┘ │
└──────────────────────────┬──────────────────────┘
                           │
                           ▼
┌─────────────────────────────────────────────────┐
│           Azure Service Bus                     │
│  Namespace · Queue / Topic · SAS / Identity     │
└──────────────────────────┬──────────────────────┘
                           │
                           ▼
┌─────────────────────────────────────────────────┐
│           API / Microserviço                    │
│   Consome msg e processa rota GET               │
└──────────────────────────┬──────────────────────┘
                           │
                           ▼
┌─────────────────────────────────────────────────┐
│   Listeners (Aggregate Report · Response Time)  │
└─────────────────────────────────────────────────┘
```

---

## Pré-requisitos

### Software

| Ferramenta | Versão mínima | Download |
|---|---|---|
| Apache JMeter | 5.6+ | https://jmeter.apache.org/download_jmeter.cgi |
| Java (JDK) | 11+ | https://adoptium.net |
| Azure Service Bus SDK | 7.x | Maven Central |

### JARs necessários no JMeter

Baixe e coloque todos na pasta `$JMETER_HOME/lib/ext/`:

```
azure-messaging-servicebus-7.x.x.jar
azure-core-1.x.x.jar
azure-core-amqp-2.x.x.jar
reactor-core-3.x.x.jar
reactor-netty-core-1.x.x.jar
reactor-netty-http-1.x.x.jar
netty-buffer-4.x.x.jar
netty-codec-4.x.x.jar
netty-common-4.x.x.jar
netty-handler-4.x.x.jar
netty-transport-4.x.x.jar
```

> **Dica:** Use o Maven para baixar todas as dependências de uma vez:
> ```bash
> mvn dependency:copy-dependencies -DoutputDirectory=./lib \
>   -Dartifact=com.azure:azure-messaging-servicebus:7.15.0
> ```

### Azure

- Namespace do Service Bus criado no portal Azure
- Queue ou Topic/Subscription configurada
- SAS Policy com permissão `Send` e `Listen`, ou Managed Identity configurada
- String de conexão (`Endpoint=sb://...`) ou Application Registration (OAuth)

---

## Estrutura de Diretórios

```
jmeter-azure-servicebus/
│
├── README.md                          # Este arquivo
│
├── test-plan/
│   └── azure-servicebus-get-test.jmx  # Test Plan principal do JMeter
│
├── scripts/
│   ├── producer.groovy                # Publica mensagem no Service Bus
│   ├── consumer-check.groovy          # Valida consumo da mensagem (opcional)
│   └── teardown.groovy                # Limpeza de recursos após o teste
│
├── config/
│   ├── dev.properties                 # Variáveis para ambiente de desenvolvimento
│   ├── staging.properties             # Variáveis para ambiente de staging
│   └── prod.properties                # Variáveis para produção (sem segredos!)
│
├── docs/
│   └── arquitetura.md                 # Detalhes de arquitetura e decisões técnicas
│
└── results/                           # Gerado automaticamente — não versionar
    ├── aggregate-report.csv
    └── response-times.jtl
```

---

## Configuração do Ambiente

### 1. Arquivo de propriedades por ambiente

Copie o arquivo de template e preencha com os valores do seu ambiente:

```bash
cp config/dev.properties.template config/dev.properties
```

**Estrutura do arquivo `.properties`:**

```properties
# config/dev.properties

# Azure Service Bus
SERVICE_BUS_CONN_STRING=Endpoint=sb://seu-namespace.servicebus.windows.net/;SharedAccessKeyName=RootManageSharedAccessKey;SharedAccessKey=SEU_TOKEN
SERVICE_BUS_QUEUE=nome-da-fila

# API alvo
BASE_URL=seu-servico.azurewebsites.net
BASE_PATH=/api/v1
ENDPOINT=/sua-rota
PROTOCOL=https

# Autenticação da API (se necessário)
API_TOKEN=seu-bearer-token

# Parâmetros de carga
THREAD_COUNT=10
RAMP_UP_SECONDS=5
LOOP_COUNT=100
THINK_TIME_MS=500
```

> **Segurança:** Nunca versione arquivos `.properties` com credenciais reais.
> Adicione `config/dev.properties`, `config/staging.properties` e `config/prod.properties`
> ao `.gitignore`. Use variáveis de ambiente ou Azure Key Vault em pipelines CI/CD.

### 2. Variáveis de ambiente (alternativa segura)

Em vez de arquivos `.properties`, você pode injetar via linha de comando:

```bash
jmeter -n -t test-plan/azure-servicebus-get-test.jmx \
  -JSERVICE_BUS_CONN_STRING="$AZURE_SB_CONN_STR" \
  -JSERVICE_BUS_QUEUE="minha-fila" \
  -JBASE_URL="api.meuservico.com" \
  -l results/resultado.jtl
```

---

## Estrutura do Test Plan

O arquivo `.jmx` está organizado da seguinte forma:

```
Test Plan
├── User Defined Variables          ← Todas as variáveis centralizadas aqui
├── HTTP Cookie Manager             ← Gerencia cookies entre requisições
├── HTTP Cache Manager              ← Controle de cache HTTP
│
└── Thread Group (Carga Principal)
    ├── JSR223 Sampler              ← Publicar mensagem no Service Bus
    │   └── [scripts/producer.groovy]
    │
    ├── Think Time (Constant Timer) ← Simula tempo real entre ações
    │
    ├── HTTP Request — GET /rota
    │   ├── HTTP Header Manager     ← Content-Type, Authorization
    │   ├── Response Assertion      ← Valida HTTP 200
    │   └── JSON Assertion          ← Valida campos do body
    │
    ├── JSR223 PostProcessor        ← Extrai dados da resposta (opcional)
    │
    └── Listeners
        ├── Aggregate Report
        ├── View Results Tree       ← Desativar em carga real
        └── Response Time Graph
```

### Configuração do Thread Group

| Parâmetro | Valor recomendado | Descrição |
|---|---|---|
| Number of Threads | `${THREAD_COUNT}` | Usuários simultâneos |
| Ramp-up Period | `${RAMP_UP_SECONDS}` | Tempo para atingir o máximo de threads |
| Loop Count | `${LOOP_COUNT}` | Iterações por thread |
| Same user on each iteration | `true` | Mantém cookies/sessão entre loops |

---

## Scripts Groovy

### producer.groovy — Publicar no Service Bus

```groovy
// scripts/producer.groovy
// Linguagem: Groovy | JMeter: JSR223 Sampler

import com.azure.messaging.servicebus.ServiceBusClientBuilder
import com.azure.messaging.servicebus.ServiceBusMessage

// ── Configurações via variáveis do JMeter ──────────────────────────────────
def connectionString = vars.get("SERVICE_BUS_CONN_STRING")
def queueName        = vars.get("SERVICE_BUS_QUEUE")
def threadNum        = ctx.getThreadNum()
def iteration        = vars.get("iteration") ?: "1"

if (!connectionString || !queueName) {
    SampleResult.setResponseCode("500")
    SampleResult.setResponseMessage("Variáveis SERVICE_BUS_CONN_STRING ou SERVICE_BUS_QUEUE não configuradas")
    SampleResult.setSuccessful(false)
    return
}

// ── Criação do cliente sender ──────────────────────────────────────────────
def senderClient = new ServiceBusClientBuilder()
    .connectionString(connectionString)
    .sender()
    .queueName(queueName)
    .buildClient()

try {
    // ── Montagem da mensagem ───────────────────────────────────────────────
    def msgId     = UUID.randomUUID().toString()
    def timestamp = new Date().format("yyyy-MM-dd'T'HH:mm:ss.SSS'Z'", TimeZone.getTimeZone("UTC"))

    def payload = """{
        "id": "${msgId}",
        "threadId": ${threadNum},
        "iteration": ${iteration},
        "timestamp": "${timestamp}",
        "source": "jmeter-load-test"
    }"""

    def mensagem = new ServiceBusMessage(payload)
    mensagem.setMessageId(msgId)
    mensagem.setContentType("application/json")

    // Correlação para rastrear a mensagem ponta-a-ponta
    mensagem.setCorrelationId("jmeter-thread-${threadNum}")
    mensagem.getApplicationProperties().put("testRun", "true")

    // ── Envio ──────────────────────────────────────────────────────────────
    senderClient.sendMessage(mensagem)

    // Armazena o messageId para correlação com a resposta HTTP
    vars.put("MSG_ID", msgId)

    // Feedback ao JMeter
    SampleResult.setResponseCode("200")
    SampleResult.setResponseMessage("Mensagem enviada com sucesso")
    SampleResult.setResponseData("messageId: ${msgId}", "UTF-8")
    SampleResult.setSuccessful(true)

    log.info("[producer.groovy] Thread ${threadNum} — messageId: ${msgId}")

} catch (Exception e) {
    SampleResult.setResponseCode("500")
    SampleResult.setResponseMessage("Erro ao enviar mensagem: ${e.getMessage()}")
    SampleResult.setSuccessful(false)
    log.error("[producer.groovy] Erro no Thread ${threadNum}: ${e.getMessage()}", e)

} finally {
    senderClient.close()
}
```

### consumer-check.groovy — Verificar consumo (opcional)

```groovy
// scripts/consumer-check.groovy
// Verifica se a mensagem foi consumida (para testes de integração, não carga)

import com.azure.messaging.servicebus.ServiceBusClientBuilder
import com.azure.messaging.servicebus.models.ServiceBusReceiveMode
import java.time.Duration

def connectionString = vars.get("SERVICE_BUS_CONN_STRING")
def queueName        = vars.get("SERVICE_BUS_QUEUE")
def expectedMsgId    = vars.get("MSG_ID")

def receiverClient = new ServiceBusClientBuilder()
    .connectionString(connectionString)
    .receiver()
    .queueName(queueName)
    .receiveMode(ServiceBusReceiveMode.PEEK_LOCK)
    .buildClient()

try {
    def messages = receiverClient.receiveMessages(1, Duration.ofSeconds(5))
    def found = false

    messages.forEach { msg ->
        if (msg.getMessageId() == expectedMsgId) {
            found = true
            receiverClient.complete(msg)
            log.info("[consumer-check] Mensagem ${expectedMsgId} consumida com sucesso")
        }
    }

    SampleResult.setSuccessful(found)
    SampleResult.setResponseData(found ? "Mensagem consumida: ${expectedMsgId}" : "Mensagem não encontrada", "UTF-8")

} finally {
    receiverClient.close()
}
```

### teardown.groovy — Limpeza pós-teste

```groovy
// scripts/teardown.groovy
// Adicionar em: Test Plan > tearDown Thread Group > JSR223 Sampler

log.info("[teardown] Teste finalizado. Limpando recursos...")

// Adicione aqui lógica de limpeza:
// - Fechar conexões persistentes
// - Purgar mensagens de teste da fila
// - Registrar métricas finais em sistemas externos

def totalThreads = ctx.getThreadGroup().getNumThreads()
def testDuration = System.currentTimeMillis() - vars.get("TEST_START_TIME")?.toLong() ?: 0

log.info("[teardown] Threads: ${totalThreads} | Duração: ${testDuration}ms")
SampleResult.setSuccessful(true)
```

---

## Executando os Testes

### Modo interativo (GUI) — para desenvolvimento e debug

```bash
# Abrir JMeter com o Test Plan
$JMETER_HOME/bin/jmeter -t test-plan/azure-servicebus-get-test.jmx
```

> **Atenção:** Nunca execute testes de carga real no modo GUI. Use apenas para
> criação, ajuste e validação do plano de teste.

### Modo headless (CLI) — para carga real e CI/CD

```bash
# Com arquivo de propriedades
$JMETER_HOME/bin/jmeter \
  -n \
  -t test-plan/azure-servicebus-get-test.jmx \
  -q config/staging.properties \
  -l results/resultado-$(date +%Y%m%d-%H%M%S).jtl \
  -e -o results/html-report/

# Com variáveis inline
$JMETER_HOME/bin/jmeter \
  -n \
  -t test-plan/azure-servicebus-get-test.jmx \
  -JTHREAD_COUNT=50 \
  -JRAMP_UP_SECONDS=30 \
  -JLOOP_COUNT=200 \
  -JBASE_URL="api.meuservico.com" \
  -l results/resultado.jtl
```

### Parâmetros CLI mais usados

| Parâmetro | Descrição |
|---|---|
| `-n` | Non-GUI (headless) |
| `-t <arquivo.jmx>` | Test Plan a executar |
| `-q <arquivo.properties>` | Arquivo de propriedades |
| `-J<var>=<val>` | Define variável inline |
| `-l <arquivo.jtl>` | Arquivo de resultados |
| `-e` | Gerar relatório HTML ao final |
| `-o <diretório>` | Diretório do relatório HTML |
| `-X` | Encerrar JMeter após o teste |

### Integração CI/CD (Azure DevOps / GitHub Actions)

**Azure DevOps Pipeline:**

```yaml
# azure-pipelines.yml
steps:
  - task: Bash@3
    displayName: 'Executar Testes JMeter'
    inputs:
      targetType: inline
      script: |
        $JMETER_HOME/bin/jmeter \
          -n \
          -t test-plan/azure-servicebus-get-test.jmx \
          -JSERVICE_BUS_CONN_STRING="$(AZURE_SB_CONN_STRING)" \
          -JSERVICE_BUS_QUEUE="$(QUEUE_NAME)" \
          -JBASE_URL="$(API_BASE_URL)" \
          -JAPI_TOKEN="$(API_TOKEN)" \
          -l results/resultado.jtl \
          -e -o results/html-report/

  - task: PublishBuildArtifacts@1
    displayName: 'Publicar Relatório'
    inputs:
      pathToPublish: results/html-report
      artifactName: jmeter-report
```

**GitHub Actions:**

```yaml
# .github/workflows/load-test.yml
name: Load Test

on:
  workflow_dispatch:
  schedule:
    - cron: '0 3 * * 1'  # Toda segunda-feira às 3h

jobs:
  load-test:
    runs-on: ubuntu-latest
    steps:
      - uses: actions/checkout@v4

      - name: Install JMeter
        run: |
          wget -q https://downloads.apache.org/jmeter/binaries/apache-jmeter-5.6.3.tgz
          tar -xzf apache-jmeter-5.6.3.tgz
          echo "$PWD/apache-jmeter-5.6.3/bin" >> $GITHUB_PATH

      - name: Run Tests
        env:
          SB_CONN: ${{ secrets.AZURE_SB_CONN_STRING }}
          API_TOKEN: ${{ secrets.API_TOKEN }}
        run: |
          jmeter -n \
            -t test-plan/azure-servicebus-get-test.jmx \
            -JSERVICE_BUS_CONN_STRING="$SB_CONN" \
            -JAPI_TOKEN="$API_TOKEN" \
            -l results/resultado.jtl \
            -e -o results/html-report/

      - name: Upload Report
        uses: actions/upload-artifact@v4
        with:
          name: jmeter-html-report
          path: results/html-report/
```

---

## Analisando Resultados

### Métricas principais

| Métrica | O que indica | Threshold sugerido |
|---|---|---|
| **Average Response Time** | Tempo médio de resposta | < 500ms para GET simples |
| **90th Percentile (P90)** | 90% das requisições abaixo deste tempo | < 1000ms |
| **99th Percentile (P99)** | Pico de latência real | < 2000ms |
| **Throughput (req/s)** | Requisições processadas por segundo | Dependente do SLA |
| **Error Rate (%)** | % de respostas com falha | < 1% |

### Gerando relatório HTML

```bash
# Gerar relatório a partir de um arquivo .jtl existente
$JMETER_HOME/bin/jmeter \
  -g results/resultado.jtl \
  -o results/html-report/
```

### Listeners recomendados

**Para desenvolvimento (GUI):**
- `View Results Tree` — inspecionar request/response detalhado
- `Response Time Over Time` — identificar degradação gradual

**Para carga (headless):**
- `Aggregate Report` — throughput, P90, P95, P99
- `Active Threads Over Time` — visualizar o ramp-up
- `Transactions Per Second` — throughput em tempo real

> **Importante:** Desative o `View Results Tree` durante testes de carga.
> Ele armazena todas as respostas em memória e pode causar OutOfMemoryError.

---

## Boas Práticas de QE

### Antes do teste

- **Baseline primeiro:** Execute 1 thread × 10 iterações para validar que o fluxo completo funciona antes de escalar a carga.
- **Smoke test:** Execute com 20-30% da carga planejada para detectar problemas óbvios sem saturar o ambiente.
- **Isole o ambiente:** Nunca execute testes de carga em produção sem janela de manutenção e aprovação.

### Durante o teste

- **Monitore o sistema alvo** em paralelo: CPU, memória, conexões ativas, filas do Service Bus.
- Use `Think Time` realista entre requisições para simular comportamento humano (mínimo 200-500ms).
- Verifique o **Dead Letter Queue** do Service Bus durante o teste para identificar mensagens não processadas.

### Correlação de IDs ponta-a-ponta

Sempre use o `messageId` do Service Bus como correlação com o `X-Request-ID` da API:

```groovy
// No HTTP Header Manager, adicione:
// Header: X-Correlation-ID
// Value: ${MSG_ID}
```

Isso permite rastrear uma mensagem específica do JMeter até os logs da API.

### Segurança de credenciais

| Método | Quando usar |
|---|---|
| Azure Managed Identity | Ambiente Azure (AKS, App Service, VMs) — preferido |
| SAS Token com expiração curta | Ambientes externos ao Azure |
| Azure Key Vault + Service Principal | CI/CD corporativo |
| Variáveis de pipeline (secrets) | GitHub Actions / Azure DevOps |

**Nunca faça:**
- Versionar connection strings ou tokens no repositório
- Usar a policy `RootManageSharedAccessKey` fora de testes locais
- Deixar logs com conteúdo de mensagens sensíveis

### Limpeza de dados de teste

Identifique mensagens de teste com propriedade customizada e filtre no consumidor:

```groovy
mensagem.getApplicationProperties().put("isLoadTest", "true")
mensagem.getApplicationProperties().put("testRunId", System.getenv("BUILD_ID") ?: "local")
```

---

## Troubleshooting

### Erro: `ClassNotFoundException` ao usar o SDK do Service Bus

**Causa:** JAR do Azure Service Bus ou dependências ausentes em `$JMETER_HOME/lib/ext/`.

**Solução:**
```bash
# Verificar JARs presentes
ls $JMETER_HOME/lib/ext/ | grep azure

# Baixar dependências via Maven
mvn dependency:copy-dependencies \
  -DoutputDirectory=$JMETER_HOME/lib/ext \
  -Dartifact=com.azure:azure-messaging-servicebus:7.15.0
```

### Erro: `com.azure.core.amqp.exception.AmqpException: Unauthorized`

**Causa:** Connection string inválida ou SAS Policy sem permissão `Send`.

**Solução:**
1. Verifique a connection string no Portal Azure > Service Bus > Shared access policies
2. Certifique-se de que a policy tem `Send` marcado
3. Teste a connection string com o Azure Service Bus Explorer antes do JMeter

### Erro: `OutOfMemoryError` durante o teste

**Causa:** `View Results Tree` habilitado em teste de carga, acumulando todas as respostas.

**Solução:**
```bash
# Aumentar heap do JMeter (editar jmeter em $JMETER_HOME/bin/)
# Linha: HEAP="-Xms1g -Xmx1g -XX:MaxMetaspaceSize=256m"
# Alterar para:
HEAP="-Xms2g -Xmx4g -XX:MaxMetaspaceSize=512m"
```

E desative o `View Results Tree` ou configure para salvar apenas erros.

### Erro: Requisições GET retornando 401/403

**Causa:** Token de autenticação expirado ou variável `API_TOKEN` não configurada.

**Solução:**
```groovy
// Adicione um JSR223 PreProcessor antes do HTTP Sampler
// para renovar o token dinamicamente se necessário
def token = vars.get("API_TOKEN")
if (!token) {
    log.error("API_TOKEN não definido — configure no arquivo .properties")
    SampleResult.setSuccessful(false)
}
```

### Mensagens acumulando na Dead Letter Queue

**Causa:** A API não consegue processar as mensagens no tempo esperado (lock expirado ou erro no consumidor).

**Solução:**
1. Verifique os logs da API durante o teste
2. Aumente o `LockDuration` da fila no Portal Azure (padrão: 60s)
3. Reduza a taxa de envio com `Think Time` maior entre requisições

---

## Referências

- [Apache JMeter — Documentação oficial](https://jmeter.apache.org/usermanual/index.html)
- [Azure Service Bus SDK para Java](https://learn.microsoft.com/azure/service-bus-messaging/service-bus-java-how-to-use-queues)
- [JMeter — Best Practices](https://jmeter.apache.org/usermanual/best-practices.html)
- [Azure Service Bus — Visão geral](https://learn.microsoft.com/azure/service-bus-messaging/service-bus-messaging-overview)
- [JMeter — JSR223 com Groovy](https://jmeter.apache.org/usermanual/component_reference.html#JSR223_Sampler)
