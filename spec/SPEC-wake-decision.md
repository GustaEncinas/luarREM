# Spec: wake-decision — V1

## Objective
Decidir, a partir das épocas da noite, **quando a pessoa adormeceu** e **se deve acordar agora**.
Só funções puras. Nenhum import de Android.

## Contrato público (pacote `dev.smartalarm.watch.wakedecision`)
```kotlin
data class WakeConfig(
    val windowMillis: Long = 30 * 60_000L, // janela antes do teto
    val stillMax: Int = 10,                // ‰ — época "parada"
    val moveMin: Int = 50,                 // ‰ — movimento de sono leve / micro-despertar
    val onsetStillEpochs: Int = 15,        // épocas paradas consecutivas = adormeceu
)

object WakeDecision {
    /** Início da primeira sequência de [WakeConfig.onsetStillEpochs] épocas consecutivas (sem buraco de minuto)
     *  com activity <= stillMax. null se não houver. */
    fun sleepOnset(epochs: List<Epoch>, cfg: WakeConfig = WakeConfig()): Long?

    /** true sse: ceiling - window <= now < ceiling, já houve onset, e a ÚLTIMA época começou
     *  dentro da janela e tem activity >= moveMin. */
    fun shouldWakeNow(epochs: List<Epoch>, nowMillis: Long, ceilingMillis: Long,
                      cfg: WakeConfig = WakeConfig()): Boolean
}
```
`epochs` chega em ordem crescente de `startMillis`. Os limiares são palpites iniciais, e a
calibração usa os CSVs reais (`// ponytail:` explicando isso).

## Success Criteria (testes JVM)
- [ ] onset: 15 épocas paradas consecutivas → início da 1ª; 14 → null; buraco de minuto quebra a sequência;
      movimento no meio reinicia a contagem.
- [ ] shouldWakeNow: fora da janela → false; na janela + última época com movimento + onset → true;
      sem onset → false; última época antiga (antes da janela) → false; now >= ceiling → false
      (o teto é responsabilidade do alarme agendado); lista vazia → false.
- [ ] `./gradlew :app:testDebugUnitTest` verde.

## Boundaries
Mexa só em `wakedecision/` e `test/.../wakedecision/`. Não mude `Epoch`.
