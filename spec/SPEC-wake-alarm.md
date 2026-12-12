# Spec: wake-alarm — V1

## Objective
Tocar o alarme de forma **confiável**: agendar o teto, cancelar e antecipar. É o
módulo que garante o invariante "o alarme de teto sempre toca".

## Contrato público (pacote `dev.smartalarm.watch.wakealarm`)
```kotlin
object WakeAlarm {
    /** Agenda (ou reagenda, substituindo) o alarme em [atMillis] via AlarmManager.setAlarmClock. */
    fun schedule(context: Context, atMillis: Long)
    /** Cancela o alarme agendado. Não para um alarme que já está tocando. */
    fun cancel(context: Context)
    /** Começa a tocar imediatamente (antecipação). NÃO cancela o teto: se o toque antecipado
     *  silenciar sozinho, o teto ainda toca. Quem cancela o teto é o "Parar". */
    fun ringNow(context: Context)
}
```

## Comportamento
- `schedule` usa `setAlarmClock` (aparece como próximo alarme do sistema e é exato mesmo em Doze).
  Permissão: `USE_EXACT_ALARM` (app de despertador, concedida na instalação no API 33+). Verifique na doc oficial.
- Tocar = **vibração crescente** (amplitude sobe ao longo de ~60 s e então repete no máximo) + tela de alarme
  sobre a lockscreen, com a tela ligada e um botão grande "Parar".
- A vibração **não pode depender** de a Activity abrir: quem vibra é um componente que roda quando o alarme
  dispara (ex.: receiver → foreground service). A Activity é só a interface. Escolha o caminho canônico
  com base na doc oficial (restrições de background activity start, FGS start a partir de alarme exato,
  full-screen intent / `USE_FULL_SCREEN_INTENT`, tipo de FGS adequado no API 34+).
- Silencia sozinho depois de 10 min (constante). Silenciar por timeout **não** cancela o teto.
- "Parar" (tela ou notificação) encerra a vibração, a notificação, a Activity **e cancela o teto agendado**:
  é o "acordei" do usuário.
- O fallback do `ringNow` (alarme em ~5 s quando o FGS é recusado) usa um PendingIntent **próprio**, para não
  substituir o teto.
- Revisão T5: receiver, service e activity do alarme são `directBootAware` (o teto precisa tocar antes do
  primeiro desbloqueio após um reboot).
- `ringNow` chamado com um alarme já tocando não duplica nada.

## Success Criteria
- [ ] `schedule(now+2min)` com a tela do relógio apagada → vibra e mostra a tela no horário (±5 s).
- [ ] `schedule` duas vezes → só o último horário dispara.
- [ ] `cancel` → nada dispara.
- [ ] `ringNow` → vibra imediatamente; depois de "Parar", o teto agendado não dispara.
- [ ] `ringNow` e deixar silenciar sozinho (10 min) → o teto agendado ainda dispara.
- [ ] "Parar" encerra tudo; sem "Parar" para sozinho em 10 min.
- [ ] Build e testes verdes.

## Testing
Lógica pura (por ex. a forma de onda da vibração, se houver ramificação) → teste JVM.
O resto é verificado no relógio, com o roteiro acima (documente os passos de `adb` usados).

## Boundaries
Mexa só em `wakealarm/`, em `test/.../wakealarm/` e na seção `wake-alarm` do manifest.
