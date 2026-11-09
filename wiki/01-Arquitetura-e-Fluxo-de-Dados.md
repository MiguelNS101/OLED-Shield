# 01. Arquitetura e Fluxo de Dados Reativo

O **OLED Shield** utiliza uma arquitetura **MVVM (*Model-View-ViewModel*)** acoplada a uma **Ponte Reativa em Memória (`OledRuntimeBridge`)** e a um repositório persistente baseado em **Jetpack DataStore Preferences (`OledShieldRepository`)**.

Essa separação existe porque o aplicativo possui dois componentes de primeiro nível do Android que rodam de forma independente:
1. **`MainActivity` (UI de Configuração e Comando)**: Só está ativa enquanto o usuário configura o aplicativo.
2. **`OledOverlayService` (Serviço de Sobreposição em Segundo Plano)**: Permanece em execução enquanto o usuário está dentro do **OpenCamera**, mesmo que a `MainActivity` tenha sido destruída ou enviada para o fundo.

---

## 1. Diagrama do Fluxo de Dados Unidirecional (UDF)

```text
┌────────────────────────────────────────────────────────────────────────────┐
│                        Jetpack DataStore (Disco)                           │
│   (wakeOnSingleTap, pureBlackZeroPixels, bubbleIdleOpacity, bubbleSizeDp,  │
│    initialCorner, forceMinimumHardwareBrightness, totalProtectedSeconds)   │
└──────────────────┬──────────────────────────────────────┬──────────────────┘
                   │ settingsFlow                         │ settingsFlow
                   ▼                                      ▼
┌─────────────────────────────────────┐    ┌─────────────────────────────────┐
│       OledShieldViewModel           │    │       OledOverlayService        │
│ • Combina 10 fluxos reativos        │    │ • Escuta mudanças em tempo real │
│ • Expõe uiState: StateFlow          │    │ • Atualiza Views no WindowManager│
└──────────────────▲──────────────────┘    └──────────────┬──────────────────┘
                   │                                      │
                   │      ┌────────────────────────┐      │
                   └──────┤   OledRuntimeBridge    │◄─────┘
                          │ (StateFlows em Memória)│
                          │ • isServiceRunning     │
                          │ • isBlackoutActive     │
                          │ • currentBlackoutSecs  │
                          │ • activeBrightness     │
                          └────────────────────────┘
```

---

## 2. O Modelo de Dados: `OledShieldSettings` e `OverlayCorner`

Arquivo: `app/src/main/java/com/example/data/OledShieldRepository.kt`

### 2.1. Enumeração `OverlayCorner`
Representa os quatro cantos de ancoragem inicial para o gatilho flutuante:
- `TOP_RIGHT`: Canto superior direito (padrão).
- `TOP_LEFT`: Canto superior esquerdo.
- `BOTTOM_RIGHT`: Canto inferior direito.
- `BOTTOM_LEFT`: Canto inferior esquerdo.

Possui uma função utilitária `fromId(id: String?): OverlayCorner` que converte a string salva no DataStore de volta para o tipo enumerado com *fallback* seguro para `TOP_RIGHT`.

### 2.2. Data Class `OledShieldSettings`
Agrupa de forma imutável todos os parâmetros de calibração do escudo:
- `wakeOnSingleTap: Boolean = true`: Define se a cortina preta é desfeita com **1 toque simples** (`true`) ou exige **toque duplo em até 420ms** (`false`).
- `pureBlackZeroPixels: Boolean = true`: Quando `true`, desliga 100% dos pixels após 1,5s de confirmação inicial. Quando `false`, exibe o micro-indicador orbital com contador de tempo em órbita de Lissajous.
- `bubbleIdleOpacity: Float = 0.25f`: Opacidade do botão flutuante quando em repouso (limitada por `coerceIn(0.10f, 0.85f)`).
- `bubbleSizeDp: Int = 52`: Diâmetro do gatilho flutuante em `dp` (limitado por `coerceIn(44, 68)`).
- `initialCorner: OverlayCorner = OverlayCorner.TOP_RIGHT`: Canto inicial escolhido pelo usuário.
- `forceMinimumHardwareBrightness: Boolean = true`: Habilita a redução simultânea do brilho da janela (`0.0f`) e do sistema (`0/255`).
- `hapticFeedbackEnabled: Boolean = true`: Habilita confirmação tátil de 18ms no motor de vibração ao ativar/desativar a cortina.
- `pixelOrbitBubbleEnabled: Boolean = true`: Habilita o micro-deslocamento circular de `±2,5dp` no botão flutuante a cada 15 segundos.
- `customBubbleX: Int = -1` e `customBubbleY: Int = -1`: Coordenadas $(x, y)$ em pixels salvas quando o usuário arrasta o botão manualmente pela tela. Quando o usuário escolhe um novo canto predefinido (`setInitialCorner`), essas coordenadas são resetadas para `-1` para que o posicionamento automático no canto escolhido assuma o controle imediatamente.
- `totalProtectedSeconds: Long = 0L` e `totalBlackoutSessions: Int = 0`: Acumuladores persistentes de telemetria.

---

## 3. A Ponte de Estado em Tempo Real: `OledRuntimeBridge`

Arquivo: `app/src/main/java/com/example/data/OledShieldRepository.kt`

Como o `OledOverlayService` e a `MainActivity` rodam no mesmo processo da aplicação (`com.aistudio.oledshield.kxmzqp`), usar apenas banco de dados em disco para comunicar o segundo exato do cronômetro ou o estado instantâneo da cortina introduziria latência de I/O desnecessária.

O `object OledRuntimeBridge` atua como um *Singleton* thread-safe baseado em `MutableStateFlow`:
- `isServiceRunning: StateFlow<Boolean>`: Indica se o `OledOverlayService` está ativo em segundo plano. Ao passar para `false`, reseta automaticamente `isBlackoutActive` para `false` e `currentBlackoutElapsedSeconds` para `0L`.
- `isBlackoutActive: StateFlow<Boolean>`: Indica se a cortina preta `#000000` está cobrindo a tela neste exato instante.
- `currentBlackoutElapsedSeconds: StateFlow<Long>`: Tempo decorrido (em segundos) da sessão de escurecimento atual.
- `savedOriginalBrightness: StateFlow<Int?>`: Valor do brilho original do usuário (`0..255`) salvo antes do escurecimento, ou `null` quando a tela está em brilho normal.
- `activeBrightnessLevel: StateFlow<Int>`: Nível de brilho atualmente aplicado no sistema (`0` durante a cortina preta, ou o valor lido do sistema em modo normal).

---

## 4. Persistência Assíncrona: `OledShieldRepository`

O repositório encapsula o `DataStore<Preferences>` instanciado via *property delegate* `preferencesDataStore(name = "oled_shield_prefs")`.

### Destaques de Implementação:
1. **Sanitização Defensiva na Leitura (`settingsFlow`)**:
   - Na transformação `.map { prefs -> ... }`, todos os valores numéricos passam por `.coerceIn(...)` (`bubbleIdleOpacity` entre `0.10f` e `0.85f`; `bubbleSizeDp` entre `44` e `68`). Isso garante que, mesmo se houver dados corrompidos, a geometria da `View` no `WindowManager` nunca receba tamanhos inválidos ou opacidade `0.0f` invisível.
2. **Gravação Incremental do Tempo Protegido (`addProtectedDurationSeconds`)**:
   - Durante a cortina preta, o serviço incrementa o tempo protegido em lotes de **5 segundos** (`if (elapsed % 5L == 0L) repository.addProtectedDurationSeconds(5L)`), e ao sair da cortina preta grava o resíduo (`remainderSeconds = elapsed % 5L`).
   - **Por que gravar a cada 5 segundos em vez de a cada 1 segundo?** Para evitar escritas excessivas em memória flash (I/O de disco a cada 1s durante horas de gravação), mas ainda garantindo que, se a bateria do celular acabar no meio de uma sessão longa, a telemetria tenha precisão de até 5 segundos.

---

## 5. Coordenação de Estado: `OledShieldViewModel`

Arquivo: `app/src/main/java/com/example/ui/OledShieldViewModel.kt`

O `OledShieldViewModel` estende `AndroidViewModel` e consolida **10 fluxos reativos independentes** em um único `StateFlow<OledShieldUiState>` usando o operador `combine(...)`:

1. `repository.settingsFlow` (configurações persistidas no DataStore)
2. `_hasOverlayPermission` (resultado de `Settings.canDrawOverlays(context)`)
3. `_hasWriteSettingsPermission` (resultado de `Settings.System.canWrite(context)`)
4. `_isOpenCameraInstalled` (verificação via `PackageManager.getPackageInfo("net.sourceforge.opencamera", 0)`)
5. `_isInAppBlackoutPreview` (estado do modo de teste de cortina preta dentro da própria Activity)
6. `OledRuntimeBridge.isServiceRunning`
7. `OledRuntimeBridge.isBlackoutActive`
8. `OledRuntimeBridge.currentBlackoutElapsedSeconds`
9. `OledRuntimeBridge.savedOriginalBrightness`
10. `OledRuntimeBridge.activeBrightnessLevel`

O fluxo combinado é convertido em `StateFlow` com política `SharingStarted.WhileSubscribed(5000)`, mantendo a assinatura ativa por 5 segundos durante rotações de tela para evitar recálculos desnecessários.
