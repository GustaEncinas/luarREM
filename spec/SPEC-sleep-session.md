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

**Revisão T5 (aplicar):**
- O serviço encerra a sessão por timer no `ceiling` também, não só quando chega uma época: sem sensor, a sessão
  não pode ficar "ativa" para sempre.
- Ao (re)iniciar a gravação, as épocas já gravadas no CSV da noite são recarregadas, para um restart não zerar o onset.
- A janela de debug é lida do intent só quando a Activity é criada do zero (`savedInstanceState == null`),
  e aparece na tela antes do "Dormir".
- **Direct Boot:** o estado da sessão fica no storage *device-protected*. O `BootReceiver` também escuta
  `LOCKED_BOOT_COMPLETED` e, nele, só faz `schedule`/`ringNow` (que não tocam em arquivos CE). O serviço de
  gravação só sobe no `BOOT_COMPLETED`.

**Reinício do relógio (invariante):** o Android apaga os alarmes no boot. Um receiver de
`BOOT_COMPLETED` lê o estado salvo: sessão ativa com teto no futuro → `WakeAlarm.schedule(ceiling)` e
reinicia o `SleepSessionService`; com teto já passado → `WakeAlarm.ringNow()` se passou há menos de
10 min, senão limpa o estado. Confirme na doc se o tipo de FGS escolhido pode ser iniciado a partir de
`BOOT_COMPLETED` no API 35+.

**Aprendizados dos módulos já prontos (leia o código deles):**
- `wake-alarm` já declara `FOREGROUND_SERVICE`, `WAKE_LOCK`, `POST_NOTIFICATIONS`, `USE_EXACT_ALARM` e
  `SYSTEM_ALERT_WINDOW`. A `MainActivity` precisa **pedir `POST_NOTIFICATIONS` em runtime**.
- O Wear OS não tem full-screen intent: a tela do alarme só abre sozinha com
  `adb shell appops set dev.smartalarm.watch SYSTEM_ALERT_WINDOW allow`. Se `Settings.canDrawOverlays()`
  for false, mostre um aviso curto na tela inicial, sem bloquear o "Dormir" (a vibração funciona sem isso).
- `MotionRecorder` precisa de start/stop na main thread e de um processo em foreground (o FGS). Ele loga
  `wakeUp=false` quando só existe o acelerômetro comum; nesse caso o serviço segura um `PARTIAL_WAKE_LOCK`
  enquanto a sessão estiver ativa (`// ponytail:`).
- Com batching, as épocas chegam em rajadas a cada ~2 min, não 1 por minuto. A decisão roda para cada
  época entregue, na ordem.
- `WakeAlarm.ringNow()` é seguro de chamar a partir do serviço: se o Android recusar o FGS, ele cai para
  um alarme em ~5 s.
- O `schedule()` usa a launcher activity como "show intent"; a `MainActivity` precisa ser a launcher.

Estado da sessão (ativa? teto?) em `SharedPreferences`; é a fonte da verdade para a tela.

## Success Criteria
- [ ] Teste JVM de `nextCeiling` (antes/depois do horário, virada de dia, horário igual a agora).
- [ ] No relógio: Dormir com teto daqui a 4 min → notificação aparece, CSV cresce (em rajadas de ~2 min),
      e o alarme toca no teto (ou antes, se você mexer o braço dentro da janela).
      Para testar, sobrescreva a janela via constante de debug, sem mudar o padrão de 30 min.
- [ ] Cancelar → nada toca, serviço e notificação somem.
- [ ] Matar o processo (`adb shell am crash dev.smartalarm.watch`; `am kill` não mata processo com FGS e
      `am force-stop` apaga os alarmes) durante a sessão → o teto toca mesmo assim.
- [ ] Reboot com o relógio bloqueado por senha e **sem desbloquear** → `dumpsys alarm` mostra o teto, e ele toca.
- [ ] Reboot com sessão ativa (`adb reboot`) → `adb shell dumpsys alarm` mostra o teto de novo.
- [ ] Build, testes e lint verdes.

## Boundaries
Mexa só em `sleepsession/`, `test/.../sleepsession/`, na seção `sleep-session` do manifest e em `res/`.
Use apenas as APIs públicas de `WakeAlarm`, `MotionRecorder` e `WakeDecision`.
