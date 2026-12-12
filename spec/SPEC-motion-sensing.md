# Spec: motion-sensing — V1

## Objective
Transformar o acelerômetro do pulso em uma série de `Epoch` (1 por minuto) gastando
pouca bateria a noite toda, e gravar cada época em CSV para calibração.

## Contrato público (pacote `dev.smartalarm.watch.motionsensing`)
```kotlin
data class Epoch(val startMillis: Long, val activity: Int)   // já existe em Epoch.kt — não mude

class MotionRecorder(context: Context, csvFile: File, onEpoch: (Epoch) -> Unit) {
    fun start()   // registra o sensor; idempotente
    fun stop()    // desregistra, fecha a época corrente e o arquivo; idempotente
}
```
`MotionRecorder` é uma classe comum (não é Service). Quem garante que o processo
fica vivo é o foreground service do `sleep-session`.

## Comportamento
- Acelerômetro com **batching** em hardware (`registerListener(..., samplingPeriodUs, maxReportLatencyUs)`):
  ~10 Hz pedidos, latência máxima de alguns minutos. Prefira a variante *wake-up* do sensor
  (`getDefaultSensor(TYPE_ACCELEROMETER, true)`), para a FIFO não perder dados com o processador
  dormindo. Se não existir, use a comum e marque com `// ponytail:`. Confirme na doc oficial.
- Métrica (revisada após o 1º teste no relógio, 2026-12-12): para cada amostra, `moved = ‖a_t − a_{t−1}‖ > 0.3 m/s²`
  (diferença **vetorial** entre amostras consecutivas; constante = botão de calibração). Assim conta tanto
  solavanco quanto **mudança de orientação** (virar o pulso, virar na cama), que a métrica antiga
  `|‖a‖ − g|` não enxergava porque o módulo da gravidade não muda ao girar.
  A primeira amostra (sem anterior) não conta como movimento. A amostra anterior atravessa a virada de época.
  `activity = moved * 1000 / total` da época (‰, 0..1000, independente da taxa de amostragem).
  Evidência do teste: braço mexendo a cada poucos segundos deu só 14–45‰ na métrica antiga.
- Época = minuto de relógio de parede. Converta `event.timestamp` (nanos desde o boot, base
  `elapsedRealtimeNanos`) para wall-clock. Uma época fecha quando chega uma amostra do minuto
  seguinte, ou em `stop()`. Minuto sem nenhuma amostra = **nenhuma** época (não invente zero).
- A lógica de agregação fica numa unidade pura testável (ex.: `EpochAggregator`), separada do Android.
- CSV: cabeçalho `start_iso,start_millis,activity`, uma linha por época, com flush a cada linha
  (se o processo morrer, perde no máximo a época corrente).

## Success Criteria
- [ ] Testes JVM do agregador: amostras paradas → 0‰; **rotação lenta com módulo constante = g → conta como
      movimento** (regressão do 1º teste no relógio); metade movendo → ~500‰; virada de minuto fecha a época;
      gap de minutos sem amostra não gera época; `stop` fecha a época parcial.
- [ ] No relógio: 5 min gravando com o pulso parado e depois mexendo → CSV com 5 linhas e valores coerentes.
- [ ] Build e testes verdes.

## Boundaries
Mexa só em `motionsensing/` (exceto `Epoch.kt`), em `test/.../motionsensing/` e na seção
`motion-sensing` do manifest (provavelmente vazia: acelerômetro a 10 Hz não exige permissão; confirme).
