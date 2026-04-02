// ============================================================
// teardown.groovy
// JMeter tearDown Thread Group — Limpeza de recursos pós-teste
// Adicionar em: Test Plan > tearDown Thread Group > JSR223 Sampler
// Linguagem: Groovy
// ============================================================

log.info("[teardown] Iniciando limpeza de recursos do teste...")

try {
    def testStartTime = vars.get("TEST_START_TIME")?.toLong()
    def testDuration  = testStartTime ? (System.currentTimeMillis() - testStartTime) : 0
    def totalThreads  = ctx.getThreadGroup()?.getNumThreads() ?: 0

    log.info("========================================")
    log.info("[teardown] Resumo do teste:")
    log.info("[teardown]   Threads utilizados : ${totalThreads}")
    log.info("[teardown]   Duração total (ms) : ${testDuration}")
    log.info("[teardown]   Run ID             : ${System.getenv('BUILD_ID') ?: 'local'}")
    log.info("========================================")

    // Adicione aqui lógica de limpeza adicional:
    // - Purgar mensagens de teste da fila (filtrando por isLoadTest=true)
    // - Registrar métricas finais em sistemas de observabilidade
    // - Enviar notificação Slack/Teams com resultado

    SampleResult.setSuccessful(true)
    SampleResult.setResponseData("Teardown concluído com sucesso", "UTF-8")

} catch (Exception e) {
    log.error("[teardown] Erro durante limpeza: ${e.getMessage()}", e)
    SampleResult.setSuccessful(false)
}
