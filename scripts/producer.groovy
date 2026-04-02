// ============================================================
// producer.groovy
// JMeter JSR223 Sampler — Publica mensagem no Azure Service Bus
// Linguagem: Groovy
// ============================================================

import com.azure.messaging.servicebus.ServiceBusClientBuilder
import com.azure.messaging.servicebus.ServiceBusMessage

// ── Configurações via variáveis do JMeter ───────────────────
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

// ── Criação do cliente sender ────────────────────────────────
def senderClient = new ServiceBusClientBuilder()
    .connectionString(connectionString)
    .sender()
    .queueName(queueName)
    .buildClient()

try {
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
    mensagem.setCorrelationId("jmeter-thread-${threadNum}")
    mensagem.getApplicationProperties().put("isLoadTest", "true")
    mensagem.getApplicationProperties().put("testRunId", System.getenv("BUILD_ID") ?: "local")

    senderClient.sendMessage(mensagem)

    // Armazena o messageId para correlação com a resposta HTTP
    vars.put("MSG_ID", msgId)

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
