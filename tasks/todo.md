# Todo — Smart Alarm Watch V1

- [x] T1 wake-alarm — Acceptance: SPEC-wake-alarm Success Criteria · Verify: build+tests; roteiro no relógio · Files: wakealarm/*, manifest (seção)
- [x] T2 motion-sensing — Acceptance: SPEC-motion-sensing · Verify: testes do agregador; 5 min no relógio · Files: motionsensing/*, test
- [x] T3 wake-decision — Acceptance: SPEC-wake-decision · Verify: testDebugUnitTest · Files: wakedecision/*, test
- [x] T4 sleep-session — Acceptance: SPEC-sleep-session · Verify: build+tests+lint; roteiro no relógio · Files: sleepsession/*, manifest (seção), res
- [x] T5 review — code-reviewer no diff total; achados corrigidos
- [~] T6 instalar no Galaxy Watch 8 e rodar os roteiros das SPECs
  - [x] Instalação no SM-L320 (API 36), permissões e appops OK (2026-12-12)
  - [x] Alarme: dispara no horário com app em background e tela apagada; tela abre sozinha (SAW); vibração crescente USAGE_ALARM; "Parar" encerra e cancela
  - [x] A (teto): tocou no teto 16:01
  - [x] A2 (antecipação): 1ª tentativa falhou (métrica de módulo cega à rotação, pico 45‰ < 50‰) → métrica trocada para delta vetorial;
        2ª tentativa: parado 3‰, movimento 337‰, tocou 16:21:00 com teto 16:25; "Parar" cancelou o teto
  - [ ] A3 (toque antecipado silencia sozinho → teto toca de novo)
  - [ ] B (Cancelar) · C (am crash) · D (reboot com senha, sem desbloquear)
  - [ ] 1ª noite real: medir bateria (acelerômetro do GW8 é non-wakeUp, FIFO 300 → wake lock a noite toda) e o "parado" no pulso vs. stillMax=10
