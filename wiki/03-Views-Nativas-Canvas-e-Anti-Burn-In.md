# 03. Views Nativas em Canvas, Física de Toque e Algoritmos Anti-Burn-In

Arquivo principal: `app/src/main/java/com/example/service/OledOverlayViews.kt`

Para as janelas anexadas ao `WindowManager` dentro do `OledOverlayService`, o aplicativo utiliza duas subclasses diretas de `android.view.View` desenhadas via `android.graphics.Canvas` com objetos `Paint` pré-alocados: **`FloatingTriggerBubbleView`** e **`BlackoutCurtainView`**.

### Por que usar `View` Nativa (`Canvas`) em vez de `ComposeView` no Serviço?
1. **Sem Dependência de `LifecycleOwner` / `ViewModelStoreOwner` de Janela**: Uma `ComposeView` adicionada diretamente ao `WindowManager` exige a criação manual de árvores de ciclo de vida (`SavedStateRegistryOwner`), aumentando o consumo de memória RAM em segundo plano.
2. **Alocação Zero no `onDraw`**: Todos os objetos `Paint` e `RectF` são instanciados uma única vez no `init`, garantindo zero pressão no *Garbage Collector* (GC) durante gravações de vídeo 4K/60fps no OpenCamera.
3. **Respeito Estrito ao `FLAG_NOT_FOCUSABLE`**: Permite controle direto em nível de bit sobre `onTouchEvent` sem interceptar eventos de teclado Bluetooth.

---

## 1. Análise Ponto a Ponto: `FloatingTriggerBubbleView`

A `FloatingTriggerBubbleView` renderiza o ícone flutuante de disparo que fica sobreposto no canto da tela enquanto o usuário utiliza o OpenCamera.

### 1.1. Geometria Visual e Paleta *Darkroom*
No método `onDraw(canvas: Canvas)`, o botão é desenhado em quatro camadas concêntricas pensadas para emitir o mínimo de luz e preservar a adaptação noturna da visão humana (*scotopic vision*):
1. **Disco de Fundo Carbono (`#0D0D0F`)**: Oferece contraste sobre o visor da câmera.
2. **Anel Tático Externo em Vermelho-Noturno (`#FF3B30`)**: O comprimento de onda vermelho (~620–750 nm) é o que menos degrada o subpixel OLED (subpixels azuis possuem maior energia de *bandgap* e degradam mais rápido) e não contrai a pupila do fotógrafo no escuro.
3. **Arcos de Abertura em Âmbar (`#FF9F0A`)**: Dois arcos simétricos de `70°` (`-35°` e `145°`) remetendo ao anel de abertura de uma lente fotográfica.
4. **Símbolo Central de Eclipse**: Desenhado através de dois círculos sobrepostos (um círculo preenchido em `#FF3B30` subtraído por um segundo círculo deslocado em `#0D0D0F`), criando uma lua crescente nítida em qualquer densidade de tela (`dpi`).

### 1.2. Algoritmo de *Pixel Orbit* no Próprio Botão Flutuante
Se o próprio botão flutuante ficasse 100% estático no canto da tela por horas antes de o usuário ativar a cortina preta, ele mesmo poderia causar retenção de imagem. Para evitar isso:
- Ao criar a janela no `OledOverlayService`, o tamanho da janela inclui uma folga interna de **8dp** (`sizePx = (bubbleSizeDp + 8) * density`).
- Um `Runnable` agendado no `Handler(Looper.getMainLooper())` incrementa `orbitStep` de `0` a `11` a cada **15 segundos** (`orbitStep = (orbitStep + 1) % 12`).
- No `onDraw`, o centro $(cx, cy)$ do desenho é deslocado suavemente em uma órbita circular de raio `2,5dp` ($30^\circ$ por passo):
  $$\theta = \text{orbitStep} \times 30^\circ$$
  $$\Delta x = \cos(\theta) \times 2.5\text{dp}, \quad \Delta y = \sin(\theta) \times 2.5\text{dp}$$
- Dessa forma, os subpixels acionados pelo anel do botão alternam continuamente ao longo de uma circunferência de `5dp` de diâmetro sem que o usuário perceba qualquer salto brusco.

### 1.3. Efeito *Idle Anti-Burn-In Dimming* (Esmaecimento em Repouso)
- Sempre que o usuário toca ou move o botão (`ACTION_DOWN`), um `ValueAnimator` eleva a opacidade (`alpha`) para `0.95f` em `120ms` para dar feedback visual imediato.
- Quando o usuário solta o dedo (`ACTION_UP`), o método `scheduleIdleDim()` agenda o `idleDimRunnable` para **2.800ms (2,8 segundos)** depois.
- Após 2,8 segundos sem interação, um `ValueAnimator` de `450ms` reduz suavemente o `alpha` da `View` até o nível configurado pelo usuário (`idleOpacity`, padrão `0.25f` ou `25%`), reduzindo em 75% a emissão luminosa do próprio gatilho.

### 1.4. Máquina de Estados de Toque (`onTouchEvent`)
O método `onTouchEvent` distingue três gestos distintos sem conflito:
1. **Toque Simples (*Single Tap*)**:
   - Em `ACTION_DOWN`, registra `downRawX` e `downRawY` (coordenadas absolutas na tela física) e inicia um timer de `650ms` para toque longo (`longPressRunnable`).
   - Se `ACTION_UP` ocorrer antes de `650ms` e o deslocamento for menor que o `scaledTouchSlop` do dispositivo (`!isDragging && !longPressTriggered`), dispara `onTriggerBlackout()`, ativando a cortina preta instantaneamente.
2. **Arraste Livre (*Drag*)**:
   - Em `ACTION_MOVE`, calcula $\Delta x = \text{rawX} - \text{downRawX}$ e $\Delta y = \text{rawY} - \text{downRawY}$.
   - Assim que $|\Delta x| > \text{touchSlop}$ ou $|\Delta y| > \text{touchSlop}$, marca `isDragging = true`, cancela o timer de toque longo e atualiza a posição $(x, y)$ da janela no `WindowManager` em tempo real, salvando a nova posição no `DataStore`.
3. **Toque Longo (*Long Press* — 650ms)**:
   - Se o usuário mantiver o dedo pressionado sem arrastar por `650ms`, dispara uma vibração curta e traz a `MainActivity` do **OLED Shield** de volta para a frente caso o usuário queira ajustar alguma configuração rapidamente.

---

## 2. Análise Ponto a Ponto: `BlackoutCurtainView`

A `BlackoutCurtainView` é a responsável pelo escurecimento total da tela quando o gatilho flutuante é tocado.

### 2.1. Emissão Zero (`#000000` Puro)
A primeira instrução de `onDraw(canvas: Canvas)` é:
```kotlin
canvas.drawColor(Color.BLACK)
```
Como o formato da janela no `WindowManager` é `PixelFormat.OPAQUE` e a cor é `#000000` (`R=0, G=0, B=0`), os transistores TFT de cada pixel do display AMOLED cortam a tensão elétrica dos diodos orgânicos, desligando fisicamente a emissão de fótons na tela.

### 2.2. Confirmação Transitória de 1,5s e Modo *100% Breu Absoluto*
Quando a cortina preta é acionada (`onBlackoutEngaged()`):
- Durante os primeiros **1.500ms (1,5 segundo)**, a flag `showBriefInitialHint` fica `true`, exibindo uma linha minimalista em fonte monoespaçada com `Color.argb(68, 255, 59, 48)` (apenas subpixels vermelhos com ~26% de opacidade sobre fundo preto):
  `OLED 0% • BLUETOOTH ATIVO • TOQUE 1X P/ VOLTAR`
- Exatamente após `1.500ms`, o `hideInitialHintRunnable` define `showBriefInitialHint = false` e chama `invalidate()`.
- A partir desse instante, no modo padrão (**100% Breu Absoluto**), **absolutamente nenhum elemento gráfico é desenhado**: 100% dos pixels da tela permanecem em `#000000` puro.

### 2.3. Curvas Paramétricas de Lissajous no Modo *Micro-Indicador Orbital*
Caso o usuário desative o modo *100% Breu Absoluto* e escolha o **Micro-Indicador Orbital** (`pureBlackZeroPixels = false`) para visualizar um pequeno ponto e o cronômetro da sessão:
- Para garantir que nem mesmo esse pequeno indicador marque a tela ao longo de horas, sua posição $(x, y)$ nunca fica parada: a cada 15 segundos (`orbitStep = (orbitStep + 1) % 24`), a coordenada é recalculada usando uma **curva paramétrica de Lissajous** defasada:
  $$\alpha = \text{rad}(\text{orbitStep} \times 15^\circ)$$
  $$\beta = \text{rad}(\text{orbitStep} \times 25^\circ + 45^\circ)$$
  $$X_{\text{orbit}} = 0.5 \cdot W + 0.18 \cdot W \cdot \cos(\alpha)$$
  $$Y_{\text{orbit}} = 0.5 \cdot H + 0.18 \cdot H \cdot \sin(\beta)$$
- Como as frequências angulares de $\alpha$ ($15^\circ/\text{passo}$) e $\beta$ ($25^\circ/\text{passo}$) possuem razão não-trivial ($3:5$) e fase inicial de $45^\circ$, o indicador percorre uma trajetória bidimensional ampla pelo centro da tela sem repetir a mesma linha ou coluna.

### 2.4. Retomada Instantânea (1 Toque vs. Toque Duplo)
No `onTouchEvent(event: MotionEvent)`:
- **Modo 1 Toque Instantâneo (`wakeOnSingleTap == true`, padrão)**:
  - No exato momento em que o dedo toca a tela (`MotionEvent.ACTION_DOWN` — sem nem esperar o `ACTION_UP`), `onWakeRequested()` é invocado imediatamente, removendo a cortina preta e restaurando o brilho em menos de `16ms` (1 quadro de 60Hz).
- **Modo Toque Duplo (`wakeOnSingleTap == false`)**:
  - Compara o `System.currentTimeMillis()` atual com `lastTapTimestampMs`.
  - Se o intervalo entre os dois toques for $\le 420\text{ms}$, aciona `onWakeRequested()`.
  - Caso contrário, exibe por `1,1 segundo` o lembrete ultra-escuro `TOQUE 2X RÁPIDO PARA RETOMAR` na coordenada orbital atual e volta ao breu absoluto.
