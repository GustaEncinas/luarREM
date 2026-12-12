# Smart Alarm Watch

Despertador inteligente pessoal para o Galaxy Watch 8 (Wear OS 6). Você escolhe o **teto**
(ex.: 06:00). Nos 30 min antes dele, o relógio vibra assim que detecta movimento de sono leve.
Se não detectar, toca no teto. **O teto sempre toca.** Specs em `spec/`, plano em `tasks/`.

## 1. Preparar o relógio (uma vez)

1. Configurações → Sobre o relógio → Software → toque 5x em **Versão do software**.
2. Configurações → **Opções do desenvolvedor** → ligue **Depuração ADB** e **Depuração sem fio**
   (relógio e PC na mesma rede Wi-Fi).
3. Em Depuração sem fio → **Parear novo dispositivo**: anote `IP:PORTA` e o código.

```sh
export PATH="$HOME/Android/Sdk/platform-tools:$PATH"
adb pair IP:PORTA_DE_PAREAMENTO CODIGO
adb connect IP:PORTA            # a porta da tela principal de Depuração sem fio (é outra)
adb shell getprop ro.build.version.sdk   # precisa ser 36
```

## 2. Instalar

```sh
./gradlew :app:assembleDebug
adb install -r app/build/outputs/apk/debug/app-debug.apk
adb shell appops set dev.smartalarm.watch SYSTEM_ALERT_WINDOW allow   # a tela do alarme abre sozinha
adb shell pm grant dev.smartalarm.watch android.permission.POST_NOTIFICATIONS
adb shell dumpsys deviceidle whitelist +dev.smartalarm.watch          # recomendado: retomar sessão após crash
```

Abra o app uma vez pelo relógio (o Android só entrega o `BOOT_COMPLETED` a apps já abertos).

> Nunca use `adb shell am force-stop dev.smartalarm.watch`: isso apaga os alarmes agendados.

## 3. Testar antes de confiar numa noite de verdade

Em outro terminal: `adb logcat -s SleepSession:* MotionRecorder:* AndroidRuntime:E`

| # | Teste | Esperado |
|---|---|---|
| A | Teto = agora+4 min → Dormir, relógio parado | Notificação "Dormindo"; toca no teto; `Parar` encerra |
| A2 | `adb shell am start -W --activity-clear-task -n dev.smartalarm.watch/.sleepsession.MainActivity --ei debug_window_min 5`, teto = agora+9, 3 min parado e depois mexer o braço | Toca **antes** do teto (1–4 min depois de mexer) |
| A3 | Igual ao A2, mas **sem** apertar Parar no toque antecipado | Silencia em 10 min e **toca de novo no teto** |
| B | Dormir → Cancelar | `adb shell dumpsys alarm \| grep smartalarm` vazio; nada toca |
| C | Dormir (teto +5) → `adb shell am crash dev.smartalarm.watch` | O teto toca mesmo assim |
| D | Relógio com senha, Dormir (teto +15) → `adb reboot`, **sem desbloquear** | `dumpsys alarm` mostra o teto; ele toca |

Anote o que o log `MotionRecorder: accel=… wakeUp=… fifoMax=…` mostra no teste A:
- `wakeUp=false` → o app segura um wake lock a noite toda (gasta mais bateria);
- `fifoMax` pequeno (bem abaixo de ~1200) → o sensor acorda a CPU com frequência.
Nos dois casos, avise antes de usar em noites reais.

Também vale conferir se ele vibra com o **modo Hora de dormir / Não perturbe** ligado.

## 4. Calibrar com as suas noites

Cada noite vira `files/nights/<data_teto>.csv` (`start_iso,start_millis,activity`):

```sh
adb shell run-as dev.smartalarm.watch ls files/nights
adb shell run-as dev.smartalarm.watch cat files/nights/ARQUIVO.csv > noite.csv
```

Botões de calibração: `WakeConfig` (`wakedecision/WakeDecision.kt`: janela, `stillMax`, `moveMin`,
`onsetStillEpochs`) e `MOVEMENT_THRESHOLD` (`motionsensing/EpochAggregator.kt`).

## Limitações conhecidas (aceitas na V1)

- No Galaxy Watch 8 o acelerômetro é *non-wakeUp* (FIFO de 300 amostras): o app segura um wake lock durante
  toda a sessão. Meça a bateria na primeira noite; se pesar, a saída é o Samsung Health Sensor SDK (V2).
- Sem o `appops` do passo 2, o alarme vibra e mostra uma notificação com "Parar", mas a tela não abre sozinha
  (o Wear OS não tem full-screen intent).
- A decisão sai quando a época do minuto fecha: no GW8 (com wake lock) isso foi imediato na virada do minuto;
  com sensor *wakeUp* e batching de 2 min, o atraso pode chegar a 1–4 min.
- Reboot de madrugada sem desbloquear: se você apertar "Parar" no teto e desbloquear até 10 min depois,
  pode tocar uma segunda vez.
- Depois que um toque antecipado silencia sozinho, a tela não mostra mais "Cancelar"; o teto ainda toca.
- Antes do primeiro desbloqueio após um reboot, não há gravação de movimento (só o alarme funciona).
