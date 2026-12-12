# Plan — Smart Alarm Watch V1

Fonte: spec/capability-map.md + spec/SPEC-*.md

## Fases
1. **Paralelo** (worktrees isolados, só compartilham `Epoch.kt`):
   - T1 wake-alarm · T2 motion-sensing · T3 wake-decision
   - Checkpoint: merge dos 3 em `main`; `assembleDebug testDebugUnitTest` verde.
2. **Sequencial:** T4 sleep-session (depende das APIs de T1–T3).
   - Checkpoint: build, testes e lint verdes.
3. **Review:** code-reviewer (5 eixos) no diff total → corrigir achados.
4. **No relógio** (precisa do usuário: pareamento ADB): instalar e seguir os roteiros das SPECs.

## Riscos
- Alarme não abrir a tela por restrição de background activity start → mitigação: a vibração vem
  de um componente que não depende da Activity (SPEC-wake-alarm).
- Bateria: acelerômetro a noite toda → batching em hardware e 10 Hz; medir o consumo na 1ª noite.
- Limiares chutados → CSV de cada noite + `WakeConfig` para calibrar.
- Galaxy Watch 8 não ser API 36 → `adb shell getprop ro.build.version.sdk` antes de instalar.
