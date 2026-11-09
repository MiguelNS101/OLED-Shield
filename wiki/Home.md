# OLED Shield — Documentação Técnica e Referência de Engenharia

Bem-vindo à documentação técnica completa do **OLED Shield**. Esta Wiki detalha o funcionamento interno do aplicativo ponto a ponto, cobrindo desde a física de emissão dos painéis OLED/AMOLED e o gerenciamento de janelas de sistema no Android (`WindowManagerService`) até a implementação de cada camada de código em Kotlin.

---

## 1. O Problema Físico e Operacional no Android

### 1.1. Degradação Eletroluminescente (OLED Burn-In)
Em telas **OLED** (*Organic Light-Emitting Diode*) e **AMOLED**, cada pixel é composto por subpixels orgânicos emissores de luz própria (Vermelho, Verde e Azul — tipicamente em arranjo *PenTile* ou *RGB Stripe*). Ao contrário de telas LCD (que possuem um *backlight* único traseiro), no OLED cada subpixel sofre desgaste cumulativo proporcional a dois fatores:
1. **Tempo acumulado de emissão** ($t$).
2. **Densidade de corrente elétrica / luminância aplicada** ($I \propto \text{Brilho}$).

Quando um aplicativo de câmera como o **OpenCamera** permanece aberto durante longos períodos (gravações de vídeo em tripé, *timelapses*, astrofotografia ou sessões em estúdio com disparador Bluetooth), os ícones de interface (botão de disparo, grade, histograma, indicadores de ISO/exposição e bateria) permanecem fixos nas mesmas coordenadas $(x, y)$ com alto contraste, enquanto o restante da cena varia. Isso causa **envelhecimento diferencial dos subpixels**, resultando em retenção temporária de imagem ou *burn-in* permanente.

### 1.2. A Restrição de Ciclo de Vida da Câmera no Android
No sistema operacional Android, o acesso ao hardware de câmera (`Camera2 API` / `CameraX`) está diretamente atrelado ao estado de visibilidade do processo:
- Se o usuário desligar a tela pelo botão físico *Power*, o `PowerManager` suspende o display e o `ActivityTaskManager` move a `Activity` da câmera para os estados `onPause()` $\rightarrow$ `onStop()`.
- Ao entrar em `onStop()`, o sistema operacional revoga ou pausa a sessão de captura da câmera para economizar energia e proteger a privacidade do usuário, interrompendo gravações ou desconectando o visor do **OpenCamera**.

### 1.3. A Solução do OLED Shield
Para desligar os pixels físicos da tela **sem** acionar `onPause()` ou `onStop()` no OpenCamera e **sem** interceptar eventos de teclado de disparadores Bluetooth, o OLED Shield atua diretamente no subsistema de janelas do Android (`WindowManager`):
1. Mantém o display logicamente ligado (`FLAG_KEEP_SCREEN_ON`) para que o processador e a sessão de câmera do OpenCamera continuem em estado `RESUMED`.
2. Projeta uma camada de sobreposição de sistema (`TYPE_APPLICATION_OVERLAY`) opaca na cor `#000000` (que corta a corrente elétrica de 100% dos subpixels OLED, atingindo **0.0% de APL — Average Picture Level**).
3. Reduz o controlador de brilho da janela (`screenBrightness = 0.0f`) e o registrador global de brilho do Android (`Settings.System.SCREEN_BRIGHTNESS = 0`) ao nível mínimo absoluto.
4. Preserva o foco de janela no aplicativo de câmera subjacente (`FLAG_NOT_FOCUSABLE`), permitindo que comandos de botões físicos ou controles Bluetooth (`KEYCODE_VOLUME_DOWN`, `KEYCODE_VOLUME_UP`, `KEYCODE_CAMERA`) sejam entregues diretamente ao OpenCamera.

---

## 2. Mapa de Módulos e Arquivos do Projeto

```text
app/src/main/
├── AndroidManifest.xml                  # Declaração de permissões, queries para OpenCamera e ForegroundService
├── java/com/example/
│   ├── MainActivity.kt                  # Ponto de entrada, controle de permissões, ciclo de vida e modo imersivo
│   ├── data/
│   │   └── OledShieldRepository.kt      # Persistência (DataStore), modelos de dados e ponte reativa (OledRuntimeBridge)
│   ├── service/
│   │   ├── BrightnessController.kt      # Controle de brilho em duplo estágio e backup crash-safe (SharedPreferences)
│   │   ├── OledOverlayService.kt        # ForegroundService que gerencia as janelas no WindowManager do Android
│   │   └── OledOverlayViews.kt          # Views nativas (Canvas): FloatingTriggerBubbleView e BlackoutCurtainView
│   └── ui/
│       ├── OledShieldViewModel.kt       # ViewModel MVVM combinando fluxos do DataStore e telemetria em tempo real
│       ├── OledShieldScreen.kt          # Tela principal em Jetpack Compose e comutação de cortina interna
│       ├── OledConfigComponents.kt      # Cartões de telemetria, permissões, calibração e preview em Canvas
│       └── theme/
│           ├── Color.kt                 # Paleta Darkroom True-Black (#000000, #0D0D0F, #FF3B30, #FF9F0A)
│           ├── Type.kt                  # Tipografia local (Space Grotesk, JetBrains Mono, Inter)
│           └── Theme.kt                 # Tema Material 3 estritamente escuro para economia de subpixels
```

---

## 3. Índice de Capítulos da Wiki

1. [**01. Arquitetura e Fluxo de Dados Reativo**](01-Arquitetura-e-Fluxo-de-Dados.md)
   - Padrão MVVM + *Service Bridge*, `StateFlow`, `combine` de 10 fluxos simultâneos e persistência assíncrona com Jetpack DataStore.
2. [**02. Motor de Sobreposição, WindowManager e Pass-Through Bluetooth**](02-Motor-de-Sobreposicao-e-WindowManager.md)
   - Ciclo de vida do `OledOverlayService`, flags de `WindowManager.LayoutParams`, por que `FLAG_NOT_FOCUSABLE` é indispensável para controles Bluetooth e cálculo de *Overscan Full-Bleed*.
3. [**03. Views Nativas em Canvas, Física de Toque e Algoritmos Anti-Burn-In**](03-Views-Nativas-Canvas-e-Anti-Burn-In.md)
   - Funcionamento interno do `FloatingTriggerBubbleView` e `BlackoutCurtainView`: matemática do arraste, *idle dimming*, órbita circular e curvas de Lissajous.
4. [**04. Controle de Brilho em Duplo Estágio e Recuperação Crash-Safe**](04-Controle-de-Brilho-e-Recuperacao-de-Falhas.md)
   - Operação do `BrightnessController`, diferença entre override de janela e configuração global do sistema, e proteção contra perda do brilho original.
5. [**05. Interface Jetpack Compose, Ciclo de Vida e Modo Imersivo**](05-Interface-Jetpack-Compose-e-Modo-Imersivo.md)
   - Estrutura da `MainActivity`, observação de retorno das telas de configuração do sistema (`ON_RESUME`) e ocultação completa de barras de status e navegação.
6. [**06. Pipeline CI/CD, Versionamento Semântico e Releases no GitHub Actions**](06-CI-CD-Versionamento-SemVer-e-Releases.md)
   - Detalhamento passo a passo do workflow `.github/workflows/android-ci-release.yml`, geração de chaves, cálculo SemVer e publicação automatizada.
