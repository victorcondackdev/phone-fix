# Phone Fix

App Android nativo (Kotlin + Jetpack Compose) para diagnosticar celulares antes e depois de um reparo.

## Testes

| Teste | O que verifica | Como passa |
|---|---|---|
| Bateria | Nível, estado do sistema, capacidade estimada (% da original), ciclos, temperatura, tensão, corrente de carga ao vivo | Veredito automático + confirmação |
| Tela | Vermelho, verde, azul, branco, preto e cinza em tela cheia com brilho máximo | Pixels mortos, manchas, burn-in |
| Touch | Grade em tela cheia que precisa ser toda pintada; conta multitoque | Passa sozinho a 100% |
| Alto-falante | Bipes em quantidade aleatória | Acertar a contagem |
| Auricular | Bipes roteados para o alto-falante de ligação | Acertar a contagem |
| Microfone | Grava 4 s (principal ou secundário) e toca de volta, com medidor de nível | Ouvir a própria voz |
| Vibração | Pulsos em quantidade aleatória | Acertar a contagem |
| Botões | Volume + e volume − | Passa sozinho |
| Câmera e lanterna | Foto de teste pelo app de câmera e liga/desliga o flash | Confirmação |
| Sensores | Acelerômetro, giroscópio, bússola, proximidade, luz, barômetro (valores ao vivo) | Confirmação |

Também tem: **Diagnóstico completo** (roda tudo em sequência), **Relatório** compartilhável por WhatsApp/e-mail, tela de **informações do aparelho** (modelo, Android, RAM, armazenamento, processador, tela) e botão para zerar antes do próximo aparelho. Os resultados ficam salvos no celular.

## Sobre a bateria

- **Capacidade estimada** = contador de carga ÷ nível atual, comparado com a capacidade de fábrica lida do `PowerProfile` do sistema. É uma estimativa: fica melhor com a bateria acima de 50% e o aparelho parado.
- **Ciclos** aparecem no Android 14+ (e em alguns aparelhos mais antigos que já enviam o dado).
- Alguns fabricantes não expõem corrente ou contador de carga; nesses casos o app mostra "não informado".

## Gerar o APK

**Pelo GitHub (sem instalar nada):** suba esta pasta para um repositório. O workflow `.github/workflows/build.yml` compila a cada push. Em *Actions → Build APK → Artifacts*, baixe `phone-fix-apk` e instale no celular.

**Pelo Android Studio:** abra a pasta, espere o Gradle sincronizar e rode no aparelho, ou use *Build → Build APK(s)*.

**Pela linha de comando (JDK 17 + Android SDK):**

```bash
./gradlew assembleRelease
# app/build/outputs/apk/release/app-release.apk
```

O APK de release é assinado com a chave de debug para instalar direto. Para publicar na Play Store, configure uma chave própria em `app/build.gradle.kts`.

## Requisitos

Android 8.0 (API 26) ou superior. Permissão pedida em tempo de uso: microfone.
