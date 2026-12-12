# Capability Map: Smart Alarm Watch — V1

Status: aprovado (2026-12-12)

App pessoal, standalone no Galaxy Watch 8 (Wear OS 6 / API 36), instalado via ADB.
Sem Play Store, sem app de celular, sem backend.

## Invariante (não negociável)

**O alarme de teto sempre toca.** É agendado com `AlarmManager.setAlarmClock` no
início da sessão, independente dos sensores. Sensor falhou, serviço morreu → acorda
no teto como um alarme comum. A inteligência só pode **antecipar** o alarme dentro da
janela, nunca atrasar.

## Decisões da V1 (respostas às perguntas em aberto)

- Sensores: só acelerômetro (FC/IBI fica para V2).
- Início: botão "Dormir" manual; o adormecer é detectado pelo movimento.
- Janela: 30 min antes do teto (constante `WakeConfig.windowMillis`).
- Sem soneca.

## Módulos

Módulos = pacotes Kotlin dentro de um único módulo Gradle `:app`
(`dev.smartalarm.watch.<pacote>`).

| Module id | Pacote | Responsabilidade | Depende de |
|---|---|---|---|
| `wake-alarm` | `wakealarm` | Agenda/cancela o alarme de teto; toca (vibração crescente + tela) | — |
| `motion-sensing` | `motionsensing` | `MotionRecorder`: acelerômetro em lote → `Epoch` por minuto → CSV | — |
| `wake-decision` | `wakedecision` | Funções puras: adormeceu quando? acordar agora? | `motion-sensing` (`Epoch`) |
| `sleep-session` | `sleepsession` | Tela (teto, Dormir, Cancelar) + foreground service que orquestra tudo | todos |

Ordem: `wake-alarm` ∥ `motion-sensing` ∥ `wake-decision` → `sleep-session`.
Os três primeiros só compartilham o contrato `Epoch` (já em `motionsensing/Epoch.kt`), por isso podem ser construídos em paralelo.

Mudança em relação à proposta: o foreground service saiu de `motion-sensing` e foi para
`sleep-session`. Assim `motion-sensing` não depende de ninguém. A calibração com
noites reais acontece depois da V1, usando o CSV e os parâmetros de `WakeConfig`.

## Tech Stack

Kotlin 2.5.0 (built-in Kotlin do AGP) · AGP 9.5.3 · Gradle 9.9.4 · JDK 17 ·
compileSdk 37 / minSdk 36 / targetSdk 36 · Compose for Wear OS Material3 1.7.2 ·
activity-compose 1.13.0 · JUnit 4.13.2. Sem outras dependências.

## Commands

```
Build:    ./gradlew :app:assembleDebug
Test:     ./gradlew :app:testDebugUnitTest
Lint:     ./gradlew :app:lintDebug
Install:  adb install -r app/build/outputs/apk/debug/app-debug.apk
Pull CSV: adb shell run-as dev.smartalarm.watch ls files/nights
```

## Project Structure

```
app/src/main/java/dev/smartalarm/watch/<pacote>/  → código de cada módulo
app/src/test/java/dev/smartalarm/watch/<pacote>/  → testes JVM (JUnit 4)
app/src/main/AndroidManifest.xml                  → uma seção marcada por módulo
spec/                                             → este mapa + SPEC-<module-id>.md
tasks/                                            → plan.md, todo.md
```

## Code Style

Kotlin idiomático, poucos arquivos, sem DI, sem interfaces com uma implementação.
Lógica com ramificação = função pura testável em JVM. Código Android fica fino.
Atalhos deliberados levam um comentário `// ponytail: <limite>, <como evoluir>`.

```kotlin
object WakeDecision {
    fun shouldWakeNow(epochs: List<Epoch>, nowMillis: Long, ceilingMillis: Long,
                      cfg: WakeConfig = WakeConfig()): Boolean { ... }
}
```

## Testing Strategy

Testes JVM (JUnit 4) para toda lógica pura: agregação de épocas, decisão, cálculo do
próximo teto. O que depende do Android (alarme, sensor, serviço) é verificado no relógio
real, com o roteiro de cada SPEC. Não há instrumented tests na V1.

## Boundaries

- Sempre: `./gradlew :app:assembleDebug :app:testDebugUnitTest` verde antes de commitar; mexer só no próprio pacote e na própria seção do manifest.
- Perguntar antes: adicionar dependência, mudar `build.gradle.kts`/`settings`, mudar o contrato `Epoch` ou a API pública de outro módulo.
- Nunca: atrasar ou condicionar o alarme de teto aos sensores; remover/pular testes para ficar verde; commitar `local.properties`.

## Fatos de plataforma verificados

- Samsung Health Sensor SDK funciona no relógio do usuário sem parceria, via Developer Mode. A parceria só é exigida para distribuir (relevante para a V2).
- Health Services `UserActivityState.ASLEEP` (V2: início automático da sessão).
- Wear OS 6: `BODY_SENSORS` → `android.permission.health.READ_HEART_RATE` (V2).

## Fora do escopo (V2)

- FC/IBI/HRV via Samsung Health Sensor SDK.
- Início automático via Health Services `ASLEEP`.
- Previsão de fim de ciclo (~90 min) a partir do adormecer.
- Histórico/gráficos, app de celular, tile/complication, soneca, publicação.
