# Spec: sleep-session — V1

## Objective
A tela que você usa e o serviço que conecta tudo durante a noite.

## Comportamento
**Tela (`MainActivity`, Compose for Wear OS Material3):**
- Sem sessão ativa: seletor de horário do teto (padrão: último usado, ou 06:00) + botão "Dormir".
- Com sessão ativa: "Alarme até HH:MM · janela 30 min" + botão "Cancelar".
- Pede as permissões de runtime necessárias antes de iniciar. Se alguma for negada, explica e não inicia.

**Iniciar (Dormir):**
1. `ceiling = nextCeiling(now, hh, mm)` — próxima ocorrência de HH:MM (hoje, ou amanhã se já passou). Função pura com teste.
2. `WakeAlarm.schedule(ceiling)` **primeiro** (invariante: o teto existe mesmo se o resto falhar).
3. Inicia o `SleepSessionService` (foreground, tipo adequado a sensores de saúde no API 34+; confirme na doc
   quais permissões o tipo exige) com o `ceiling`.

**`SleepSessionService`:**
- Notificação contínua: "Dormindo · alarme até HH:MM" (depois do onset: "Dormindo desde HH:MM").
- `MotionRecorder(files/nights/<yyyy-MM-dd_HHmm>.csv)`; mantém a lista de épocas em memória.
- A cada época: se `WakeDecision.shouldWakeNow(...)`, chama `WakeAlarm.ringNow()` e encerra a sessão.
- Se `now >= ceiling`: encerra (o alarme de teto já está tocando sozinho).
- Se o sistema reiniciar o serviço, ele retoma com o mesmo `ceiling` (ex.: `START_REDELIVER_INTENT`).
- Encerrar = parar o recorder, `stopForeground`, `stopSelf`, limpar o estado da sessão.

**Cancelar:** `WakeAlarm.cancel()` + parar o serviço.

Estado da sessão (ativa? teto?) em `SharedPreferences`; é a fonte da verdade para a tela.

## Success Criteria
- [ ] Teste JVM de `nextCeiling` (antes/depois do horário, virada de dia, horário igual a agora).
- [ ] No relógio: Dormir com teto daqui a 4 min → notificação aparece, CSV cresce 1 linha/min,
      e o alarme toca no teto (ou antes, se você mexer o braço dentro da janela).
      Para testar, sobrescreva a janela via constante de debug, sem mudar o padrão de 30 min.
- [ ] Cancelar → nada toca, serviço e notificação somem.
- [ ] Matar o processo (`adb shell am kill`) durante a sessão → o teto toca mesmo assim.
- [ ] Build, testes e lint verdes.

## Boundaries
Mexa só em `sleepsession/`, `test/.../sleepsession/`, na seção `sleep-session` do manifest e em `res/`.
Use apenas as APIs públicas de `WakeAlarm`, `MotionRecorder` e `WakeDecision`.
