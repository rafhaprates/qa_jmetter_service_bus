# Arquitetura e Decisões Técnicas

## Visão Geral do Fluxo

```
JMeter Thread (N usuários)
   │
   ├─ [1] JSR223 Sampler (Groovy)
   │       └─ Publica mensagem JSON no Azure Service Bus
   │              └─ messageId gerado por UUID
   │              └─ threadId e iteration para rastreamento
   │              └─ isLoadTest=true para filtro de limpeza
   │
   ├─ [2] Constant Timer (Think Time)
   │       └─ Simula tempo real entre ações do usuário
   │
   └─ [3] HTTP Request — GET /rota-alvo
           └─ X-Correlation-ID: ${MSG_ID} (rastreamento ponta-a-ponta)
           └─ Authorization: Bearer ${API_TOKEN}
           └─ Assertions: HTTP 200, JSON body, duração < 5s
```

## Decisões de Design

### Por que JSR223 com Groovy?

O JSR223 Sampler com Groovy é a forma mais eficiente de executar código Java customizado
dentro do JMeter. O Groovy tem JIT compilation nativa no JMeter, tornando-o significativamente
mais rápido que BeanShell para testes de carga. Além disso, o SDK do Azure Service Bus é
uma biblioteca Java, naturalmente compatível com Groovy.

### Por que não usar o JMS Sampler nativo?

O JMS Sampler nativo do JMeter usa o protocolo JMS genérico. O Azure Service Bus usa
o protocolo AMQP 1.0 via SDK proprietário, o que exige o uso do JSR223 com o SDK
`azure-messaging-servicebus` para máxima confiabilidade e suporte a features como
Managed Identity, Dead Letter Queue e propriedades de aplicação customizadas.

### Correlação de mensagens

Cada mensagem publicada recebe um UUID como `messageId`. Este mesmo ID é enviado
no header HTTP `X-Correlation-ID` da requisição GET. Isso permite correlacionar
qualquer problema de ponta a ponta: da publicação no Service Bus até os logs da API.

### Separação de ambientes por arquivo .properties

Os arquivos `.properties` permitem executar o mesmo `.jmx` em múltiplos ambientes
sem modificar o Test Plan. Segredos são injetados via pipeline (variáveis de ambiente)
e nunca residem no repositório.

## Escalabilidade

Para testes com alto volume (> 500 threads), considere:

- **JMeter Distributed Testing**: múltiplos JMeter workers em paralelo
- **Azure Load Testing**: serviço gerenciado baseado em JMeter na Azure
- **Ajuste de heap**: `-Xmx4g` ou mais no script de inicialização do JMeter

## Monitoramento Recomendado Durante o Teste

- Azure Monitor: métricas do Service Bus (ActiveMessages, DeadLetterMessages, IncomingMessages)
- Application Insights: latência e taxa de erros da API
- JMeter Listeners: Aggregate Report e Response Time Over Time
