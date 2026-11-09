# 05. Interface Jetpack Compose, Ciclo de Vida e Modo Imersivo

Arquivos principais:
- `app/src/main/java/com/example/MainActivity.kt`
- `app/src/main/java/com/example/ui/OledShieldScreen.kt`
- `app/src/main/java/com/example/ui/OledConfigComponents.kt`
- `app/src/main/java/com/example/ui/theme/` (`Color.kt`, `Type.kt`, `Theme.kt`)

---

## 1. Design System *Darkroom True-Black* (`ui/theme/`)

Diferente de aplicativos comuns que utilizam fundos cinza-claro ou brancos, a própria interface de configuração do **OLED Shield** foi projetada para operar com baixíssimo consumo de subpixels OLED:

- **`PitchBlack` (`#000000`)**: Fundo principal de todas as telas e caixas de métricas, mantendo os pixels de fundo fisicamente desligados.
- **`DeepCarbon` (`#0D0D0F`)** e **`ElevatedSlate` (`#16161A`)**: Superfícies dos cartões com bordas de `1dp` em `BorderSubtle` (`#24242C`), criando hierarquia visual sem elevar a luminância média do painel.
- **`NightVisionRed` (`#FF3B30`)** e **`TacticalAmber` (`#FF9F0A`)**: Cores de destaque inspiradas em salas escuras de revelação fotográfica e equipamentos de astrofotografia.
- **Tipografia Local (`res/font/`)**:
  - `Space Grotesk`: Títulos e cabeçalhos técnicos.
  - `JetBrains Mono`: Indicadores numéricos, porcentagens de opacidade, cronômetros e telemetria (`0.0%`, `52 dp`, `v1.0.0`).
  - `Inter`: Textos explicativos de alta legibilidade.

---

## 2. Sincronização Automática de Permissões via Ciclo de Vida (`MainActivity.kt`)

As duas permissões especiais utilizadas pelo aplicativo (`SYSTEM_ALERT_WINDOW` para sobreposição e `WRITE_SETTINGS` para brilho global do sistema) **não usam caixas de diálogo pop-up comuns do Android**. Em vez disso, o sistema operacional exige que o usuário seja enviado para uma tela dedicada dentro do aplicativo **Configurações** do Android (`Settings.ACTION_MANAGE_OVERLAY_PERMISSION` e `Settings.ACTION_MANAGE_WRITE_SETTINGS`).

Para que a interface do **OLED Shield** atualize os botões de **"Autorizar"** (âmbar/vermelho) para **"Ativo"** (verde) no exato instante em que o usuário volta da tela de Configurações do Android sem precisar clicar em "Atualizar", a `MainActivity` registra um `LifecycleEventObserver` dentro de um `DisposableEffect`:

```kotlin
DisposableEffect(lifecycleOwner) {
    val observer = LifecycleEventObserver { _, event ->
        if (event == Lifecycle.Event.ON_RESUME) {
            viewModel.refreshSystemStatus(context)
        }
    }
    lifecycleOwner.lifecycle.addObserver(observer)
    onDispose {
        lifecycleOwner.lifecycle.removeObserver(observer)
    }
}
```
Toda vez que a `MainActivity` volta ao primeiro plano (`ON_RESUME`), `refreshSystemStatus(context)` reavalia `Settings.canDrawOverlays(context)`, `Settings.System.canWrite(context)` e a presença do pacote `net.sourceforge.opencamera`, recompondo a UI automaticamente.

---

## 3. Lançador Inteligente para o OpenCamera (`launchCameraWithShield`)

No `OledShieldViewModel.kt`, o botão **"ABRIR OPENCAMERA + ESCUDO"** executa uma sequência automatizada:
1. Verifica se `Settings.canDrawOverlays(context)` está concedida (caso não esteja, abre imediatamente a tela de permissão).
2. Caso o `OledOverlayService` ainda não esteja rodando, inicia o serviço em primeiro plano (`OledOverlayService.startShield(context, immediateBlackout = false)`), projetando o gatilho flutuante na tela.
3. Consulta o `PackageManager` pelo pacote oficial do OpenCamera (`net.sourceforge.opencamera`) — declarado previamente na tag `<queries>` do `AndroidManifest.xml` para compatibilidade com a visibilidade de pacotes do Android 11+ (API 30+).
4. Se o OpenCamera estiver instalado, lança sua `Intent` principal. Caso não esteja instalado no aparelho de teste, faz *fallback* automático para a câmera do sistema (`MediaStore.INTENT_ACTION_STILL_IMAGE_CAMERA`).

---

## 4. Modo Full-Screen Imersivo na Cortina de Teste (`InAppBlackoutCurtainOverlay`)

Quando o usuário toca em **"TESTAR CORTINA PRETA (1 TOQUE)"** dentro do próprio aplicativo, o sistema entra em modo de breu total ocultando **tanto os ícones da barra de status superior quanto os botões de navegação inferiores** do Android.

Isso é alcançado pela ação coordenada de três camadas:

### 4.1. Substituição da Árvore do `Scaffold` (`OledShieldScreen.kt`)
Quando `uiState.isInAppBlackoutPreview || uiState.isBlackoutActive` é verdadeiro, o `OledShieldScreen` **desmonta o `Scaffold`** (que aplicava `contentWindowInsets = WindowInsets.safeDrawing`) e renderiza exclusivamente o `InAppBlackoutCurtainOverlay` ocupando `Modifier.fillMaxSize()` sobre a janela bruta.

### 4.2. Ocultação de Barras na Janela da Activity (`MainActivity.kt`)
O método `applyFullScreenBlackoutWindowMode(...)` atua simultaneamente nas APIs modernas (Android 11–16) e nas flags legadas do `decorView`:
- Define `window.attributes.screenBrightness = 0.0f`.
- Invoca `windowInsetsController.hide(WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.statusBars() or WindowInsetsCompat.Type.navigationBars() or WindowInsetsCompat.Type.captionBar())` com comportamento `BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE`.
- Aplica no `window.decorView.systemUiVisibility`:
  ```kotlin
  View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY
      or View.SYSTEM_UI_FLAG_LAYOUT_STABLE
      or View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION
      or View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN
      or View.SYSTEM_UI_FLAG_HIDE_NAVIGATION
      or View.SYSTEM_UI_FLAG_FULLSCREEN
      or View.SYSTEM_UI_FLAG_LOW_PROFILE
  ```
- Reaplica a configuração no callback `onWindowFocusChanged(hasFocus: Boolean)` para garantir que as barras não reapareçam.

### 4.3. Interceptação do Botão Voltar (`BackHandler`)
Dentro do `InAppBlackoutCurtainOverlay`, o componente declara `BackHandler(onBack = onWakeUp)`. Assim, caso o usuário pressione o gesto ou botão de "Voltar" do Android enquanto a tela está preta, em vez de fechar o aplicativo, ele apenas desativa a cortina preta e restaura o brilho normal.
