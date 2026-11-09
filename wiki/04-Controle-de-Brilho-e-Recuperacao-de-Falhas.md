# 04. Controle de Brilho em Duplo Estágio e Recuperação Crash-Safe

Arquivo principal: `app/src/main/java/com/example/service/BrightnessController.kt`

Mesmo quando um painel OLED exibe a cor preta (`#000000`), manter o registrador de brilho do hardware no mínimo absoluto durante o escurecimento cumpre três papéis fundamentais:
1. **Zero Emissão Residual em Pixels de Transição**: Durante o breve aviso de 1,5s ou no modo orbital, o controlador PWM/DC-Dimming do painel opera no menor patamar elétrico possível.
2. **Supressão Caso o Sistema Exiba Algum Toast ou Alerta**: Se o próprio sistema operacional ou o OpenCamera desenhar qualquer elemento transitório, ele será exibido com brilho mínimo (`0%`), evitando picos de luminância nos subpixels.
3. **Economia de Energia do Driver de Display (DDIC)**: Reduz a tensão de referência do circuito integrado do driver AMOLED.

---

## 1. Arquitetura de Redução de Brilho em Duplo Estágio

O **OLED Shield** implementa **dois mecanismos simultâneos e independentes** para reduzir o brilho ao mínimo absoluto:

```text
                  ┌──────────────────────────────────────────┐
                  │     Ativação da Cortina Preta OLED       │
                  └────────────────────┬─────────────────────┘
                                       │
          ┌────────────────────────────┴────────────────────────────┐
          ▼                                                         ▼
┌─────────────────────────────────────────┐     ┌─────────────────────────────────────────┐
│ ESTÁGIO 1: Override de Janela (Direto)  │     │ ESTÁGIO 2: Registrador Global do Sistema│
│ LayoutParams.screenBrightness = 0.0f    │     │ Settings.System.SCREEN_BRIGHTNESS = 0   │
│ • Não exige permissão WRITE_SETTINGS    │     │ • Ativo quando WRITE_SETTINGS concedido │
│ • Atua direto no DisplayPowerController │     │ • Muda modo Automático -> Manual        │
│ • Restaura (-1.0f) ao ocultar a janela  │     │ • Restaura brilho e modo exatos ao sair │
└─────────────────────────────────────────┘     └─────────────────────────────────────────┘
```

### 1.1. Estágio 1: Override Direto na Janela (`WindowManager.LayoutParams.screenBrightness`)
No Android, toda janela gerenciada pelo `WindowManager` possui o atributo `screenBrightness` (um `Float` entre `0.0f` e `1.0f`, ou `BRIGHTNESS_OVERRIDE_NONE = -1.0f`).
- Quando `engageBlackoutMode()` é chamado no `OledOverlayService`, ele define:
  ```kotlin
  params.screenBrightness = 0.0f
  windowManager.updateViewLayout(view, params)
  ```
- O serviço interno do Android (`DisplayPowerController`) inspeciona as janelas visíveis na tela e força imediatamente o hardware do display para o menor brilho físico suportado (`0.0f`), **mesmo que o usuário ainda não tenha concedido a permissão `WRITE_SETTINGS`**!
- Quando o usuário toca na tela para voltar (`exitBlackoutMode()`), `params.screenBrightness` volta para `BRIGHTNESS_OVERRIDE_NONE` (`-1.0f`), devolvendo o controle ao sistema instantaneamente.

### 1.2. Estágio 2: Alteração do Registrador Global (`Settings.System`)
Algumas interfaces personalizadas de fabricantes (OEMs) só reduzem o *backlight*/PWM ao patamar mínimo absoluto quando o registrador global do sistema (`Settings.System.SCREEN_BRIGHTNESS`) também é colocado em `0` e o brilho adaptativo/automático é pausado.

Quando `Settings.System.canWrite(context)` retorna `true`, o método `engageMinimumBrightness(forceSystemMinimum: Boolean)` executa:
1. Lê o brilho atual do sistema (`0..255`) via `Settings.System.getInt(contentResolver, Settings.System.SCREEN_BRIGHTNESS, 128)`.
2. Lê o modo de brilho atual (`SCREEN_BRIGHTNESS_MODE_AUTOMATIC` = `1` ou `SCREEN_BRIGHTNESS_MODE_MANUAL` = `0`).
3. Altera o modo para **Manual** (`SCREEN_BRIGHTNESS_MODE_MANUAL`) — pois, se o brilho automático permanecesse ativo, o sensor de luz ambiente tentaria aumentar o brilho novamente.
4. Grava `0` em `Settings.System.SCREEN_BRIGHTNESS`.
5. Atualiza a telemetria em tempo real via `OledRuntimeBridge.updateBrightnessTelemetry(savedOriginal = savedBrightness, currentActive = 0)`.

---

## 2. Mecanismo de Backup e Recuperação *Crash-Safe*

Um risco clássico em aplicativos que alteram `Settings.System.SCREEN_BRIGHTNESS` para `0` é: **o que acontece se o usuário ativar a cortina preta duas vezes seguidas, ou se o sistema operacional encerrar o serviço abruptamente enquanto o brilho estava em `0`?**
Se o aplicativo simplesmente lesse o brilho atual antes de escurecer sem verificar se já estava escurecido, ele acabaria salvando `0` como o "brilho original" e nunca mais restauraria o brilho verdadeiro do usuário!

O `BrightnessController` resolve isso com uma trava transacional persistida em `SharedPreferences("oled_brightness_backup", Context.MODE_PRIVATE)`:

### 2.1. Proteção Contra Sobrescrita (`KEY_IS_DIMMED`)
```kotlin
val alreadyDimmed = backupPrefs.getBoolean(KEY_IS_DIMMED, false)
val savedBrightness = if (alreadyDimmed) {
    backupPrefs.getInt(KEY_SAVED_BRIGHTNESS, currentBrightness)
} else {
    currentBrightness
}
val savedMode = if (alreadyDimmed) {
    backupPrefs.getInt(KEY_SAVED_MODE, currentMode)
} else {
    currentMode
}
```
Se `KEY_IS_DIMMED` já for `true`, o controlador preserva intocado o `KEY_SAVED_BRIGHTNESS` e o `KEY_SAVED_MODE` capturados antes do primeiro escurecimento.

### 2.2. Restauração Exata (`restoreOriginalBrightness`)
Ao despertar a tela (por toque, ação na notificação ou encerramento do serviço):
1. Verifica se `KEY_IS_DIMMED` é `true`.
2. Restaura o valor numérico original (`savedBrightness.coerceIn(1, 255)`) em `Settings.System.SCREEN_BRIGHTNESS`.
3. Restaura o modo original (`savedMode` — devolvendo ao Brilho Automático caso o usuário utilizasse Brilho Automático antes).
4. Define `KEY_IS_DIMMED = false` no `SharedPreferences`.

### 2.3. Auto-Recuperação na Inicialização (`restoreIfLeftDimmedWhenServiceInactive`)
No bloco `init` do `OledShieldViewModel`, assim que o aplicativo é aberto, ele invoca:
```kotlin
brightnessController.restoreIfLeftDimmedWhenServiceInactive(
    OledRuntimeBridge.isServiceRunning.value
)
```
Se o serviço não estiver rodando mas a flag `KEY_IS_DIMMED` tiver ficado `true` no disco (por exemplo, se o celular reiniciou ou a bateria acabou durante uma sessão com a tela preta), o brilho original é restaurado automaticamente.
