// ============================================================
// consumer-check.groovy
// JMeter JSR223 Sampler — Verifica consumo da mensagem (integração)
// Usar em testes de integração, NÃO em testes de carga
// Linguagem: Groovy
// ============================================================

import com.azure.messaging.servicebus.ServiceBusClientBuilder
import com.azure.messaging.servicebus.models.ServiceBusReceiveMode
import java.time.Duration

def connectionString = vars.get("SERVICE_BUS_CONN_STRING")
def queueName        = vars.get("SERVICE_BUS_QUEUE")
def expectedMsgId    = vars.get("MSG_ID")

if (!expectedMsgId) {
    log.warn("[consumer-check] MSG_ID não encontrado — execute o producer.groovy antes")
    SampleResult.setSuccessful(false)
    SampleResult.setResponseData("MSG_ID não definido nas variáveis JMeter", "UTF-8")
    return
}

def receiverClient = new ServiceBusClientBuilder()
    .connectionString(connectionString)
    .receiver()
    .queueName(queueName)
    .receiveMode(ServiceBusReceiveMode.PEEK_LOCK)
    .buildClient()

try {
    def messages = receiverClient.receiveMessages(10, Duration.ofSeconds(5))
    def found = false

    messages.forEach { msg ->
        if (msg.getMessageId() == expectedMsgId) {
            found = true
            receiverClient.complete(msg)
            log.info("[consumer-check] Mensagem ${expectedMsgId} consumida com sucesso")
        } else {
            // Libera outras mensagens para serem reprocessadas
            receiverClient.abandon(msg)
        }
    }

    SampleResult.setSuccessful(found)
    SampleResult.setResponseCode(found ? "200" : "404")
    SampleResult.setResponseData(
        found ? "Mensagem consumida: ${expectedMsgId}" : "Mensagem não encontrada na fila",
        "UTF-8"
    )

} catch (Exception e) {
    SampleResult.setResponseCode("500")
    SampleResult.setResponseMessage("Erro ao verificar consumo: ${e.getMessage()}")
    SampleResult.setSuccessful(false)
    log.error("[consumer-check] Erro: ${e.getMessage()}", e)

} finally {
    receiverClient.close()
}
