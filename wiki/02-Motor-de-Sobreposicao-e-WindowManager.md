# 02. Motor de Sobreposição, WindowManager e Pass-Through Bluetooth

Arquivo principal: `app/src/main/java/com/example/service/OledOverlayService.kt`

O coração técnico do **OLED Shield** é o `OledOverlayService`, um serviço em primeiro plano (`ForegroundService`) que interage diretamente com o `WindowManager` do sistema Android para gerenciar duas janelas de sobreposição distintas sobre o **OpenCamera**.

---

## 1. Configuração do Serviço em Primeiro Plano (Android 14+ / API 34+)

A partir do Android 14 (API 34), todo `ForegroundService` precisa declarar um `foregroundServiceType` explícito no `AndroidManifest.xml` e informá-lo na chamada `startForeground(...)`.

Como o OLED Shield é um utilitário de proteção de hardware e sobreposição de tela que precisa permanecer ativo por tempo indeterminado enquanto o usuário grava vídeos no OpenCamera, ele utiliza o tipo `specialUse`:

### No `AndroidManifest.xml`:
```xml
<uses-permission android:name="android.permission.FOREGROUND_SERVICE" />
<uses-permission android:name="android.permission.FOREGROUND_SERVICE_SPECIAL_USE" />

<service
    android:name=".service.OledOverlayService"
    android:enabled="true"
    android:exported="false"
    android:foregroundServiceType="specialUse">
    <property
        android:name="android.app.PROPERTY_SPECIAL_USE_FGS_SUBTYPE"
        android:value="oled_burn_in_protection_overlay_for_opencamera" />
</service>
```

### No `OledOverlayService.kt`:
```kotlin
if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
    startForeground(
        NOTIFICATION_ID,
        notification,
        ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE
    )
} else {
    startForeground(NOTIFICATION_ID, notification)
}
```
Além disso, a notificação utiliza um canal com `NotificationManager.IMPORTANCE_LOW` e `.setOnlyAlertOnce(true)`, garantindo que nenhuma vibração ou alerta sonoro da notificação atrapalhe a captação de áudio do microfone durante gravações de vídeo no OpenCamera.

---

## 2. Arquitetura de Duas Janelas no `WindowManager`

Em vez de redimensionar uma única janela entre `52dp x 52dp` e tela cheia (o que pode causar *flickering* visual ou atraso de *relayout* no compositor SurfaceFlinger do Android), o serviço mantém **duas instâncias nativas** anexadas ao `WindowManager`:

1. **`bubbleView` (`FloatingTriggerBubbleView`)**:
   - Tipo de janela: `TYPE_APPLICATION_OVERLAY` (API 26+) ou `TYPE_PHONE` (API 24–25).
   - Formato de pixel: `PixelFormat.TRANSLUCENT` (permite transparência alfa ao redor do círculo e *idle dimming*).
   - Flags: `FLAG_NOT_FOCUSABLE or FLAG_LAYOUT_IN_SCREEN`.
   - Permanece `View.VISIBLE` enquanto o usuário está enquadrando a foto/vídeo, e passa para `View.GONE` assim que a cortina preta é ativada.

2. **`curtainView` (`BlackoutCurtainView`)**:
   - Tipo de janela: `TYPE_APPLICATION_OVERLAY`.
   - Formato de pixel: `PixelFormat.OPAQUE` (otimização crítica para o SurfaceFlinger: informa ao compositor gráfico do Android que a camada é 100% opaca, permitindo que a GPU desligue a composição das camadas inferiores e envie `#000000` direto ao painel OLED).
   - Permanece `View.GONE` durante o uso normal da câmera e passa instantaneamente para `View.VISIBLE` em `< 5ms` quando acionada.

---

## 3. O Segredo do Pass-Through para Controles Bluetooth (`FLAG_NOT_FOCUSABLE`)

Um requisito fundamental para fotógrafos e videomakers que usam tripé é o disparo via **controle remoto Bluetooth** (pequenos disparadores sem fio que emulam um teclado HID Bluetooth).

### 3.1. Como o Android Roteia Eventos de Entrada (`InputDispatcher`)
No Android, o `InputDispatcher` separa os eventos de entrada em duas categorias com regras de roteamento diferentes:
1. **Eventos de Ponteiro / Toque (`MotionEvent`)**: São entregues à janela **visível e tocável** (`!FLAG_NOT_TOUCHABLE`) de maior ordem Z (*Z-order*) nas coordenadas $(x, y)$ do toque.
2. **Eventos de Tecla Física / Bluetooth HID (`KeyEvent`)**: São entregues exclusivamente à janela que detém o **Foco de Entrada (`Window Focus`)** no sistema!

Quando um disparador Bluetooth é pressionado, ele envia `KeyEvent.KEYCODE_VOLUME_UP`, `KeyEvent.KEYCODE_VOLUME_DOWN` ou `KeyEvent.KEYCODE_CAMERA`:
- Se a janela da cortina preta **não** tiver a flag `FLAG_NOT_FOCUSABLE`, ela rouba o foco de janela do **OpenCamera**. O evento `KEYCODE_VOLUME_DOWN` do controle Bluetooth vai para a cortina preta em vez do OpenCamera, e o Android apenas diminui o volume de mídia do aparelho em vez de bater a foto!
- Ao aplicar **`WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE`** na `curtainView` (junto com `isFocusable = false` e `isFocusableInTouchMode = false` na `View`):
  - **Toques na tela (`MotionEvent`)** continuam sendo capturados 100% pela `BlackoutCurtainView` (despertando a tela com 1 toque e impedindo toques acidentais nos botões do OpenCamera).
  - **Comandos do Controle Bluetooth (`KeyEvent`)** ignoram completamente a cortina preta e vão direto para o **OpenCamera**, que permanece com o foco de janela ativo em segundo plano e dispara a foto ou inicia/para a gravação normalmente!

---

## 4. Cobertura Física Completa: *Overscan Full-Bleed* (`resolveFullBleedCurtainBounds`)

Existe uma particularidade no `WindowManagerService` do Android: quando uma janela possui `FLAG_NOT_FOCUSABLE` e utiliza `width = MATCH_PARENT` e `height = MATCH_PARENT`, o sistema operacional restringe (*clamps*) o retângulo da janela à área útil entre a barra de status superior e a barra de navegação inferior (`displayFrame`).

Para garantir que a cortina preta cubra **100% dos pixels físicos do painel OLED** (incluindo o *notch*/câmera frontal, a barra de status e a barra inferior) mesmo mantendo `FLAG_NOT_FOCUSABLE`, o `OledOverlayService` combina três técnicas:

### 4.1. Flags de Extrapolação de Limites (`getCurtainFullBleedFlags`)
```kotlin
WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS or
WindowManager.LayoutParams.FLAG_LAYOUT_INSET_DECOR or
WindowManager.LayoutParams.FLAG_FULLSCREEN or
WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON or
WindowManager.LayoutParams.FLAG_DRAWS_SYSTEM_BAR_BACKGROUNDS
```
A flag **`FLAG_LAYOUT_NO_LIMITS`** instrui o `WindowManagerService` a permitir que a janela se estenda para fora dos limites das barras do sistema.

### 4.2. Geometria com Margem de Overscan (`resolveFullBleedCurtainBounds`)
Em vez de usar `MATCH_PARENT`, o serviço consulta as dimensões físicas brutas do display (`windowManager.maximumWindowMetrics.bounds` na API 30+ ou `defaultDisplay.getRealMetrics` nas APIs 24–29) e aplica uma margem de *overscan* de `320px` em todas as direções:
```kotlin
val maxDim = max(rawW, rawH)
val overscan = 320
return intArrayOf(
    -overscan,                 // x = -320
    -overscan,                 // y = -320
    maxDim + (overscan * 2),   // width cobre retrato e paisagem + 640px
    maxDim + (overscan * 2)    // height cobre retrato e paisagem + 640px
)
```
Dessa forma, independentemente de o celular estar em modo Retrato (*Portrait*) ou Paisagem (*Landscape*), a janela preta ocupa toda a matriz física do painel.

### 4.3. Invasão da Área de Cutout / Notch
```kotlin
if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
    layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS
} else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
    layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
}
```
Isso garante que a faixa de pixels ao redor do furo da câmera frontal (*punch-hole* ou *notch*) também seja preenchida por `#000000`.
