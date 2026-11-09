# 🛡️ OLED Shield

**Utilitário de Cortina Preta (`#000000` • 0% APL) e Redução Automática de Brilho Mínimo com Gatilho Flutuante para Gravações Longas, Timelapses e Astrofotografia no OpenCamera.**

[![Android CI/CD](https://img.shields.io/badge/GitHub_Actions-CI%2FCD_Automated_Release-FF3B30?logo=githubactions&logoColor=white)](.github/workflows/android-ci-release.yml)
[![Kotlin](https://img.shields.io/badge/Kotlin-2.2.10-7F52FF?logo=kotlin&logoColor=white)](https://kotlinlang.org/)
[![Jetpack Compose](https://img.shields.io/badge/Jetpack_Compose-Material_3-30D158?logo=jetpackcompose&logoColor=white)](https://developer.android.com/jetpack/compose)
[![API](https://img.shields.io/badge/API-24%2B%20(Android%207.0--16)-FF9F0A?logo=android&logoColor=white)](app/build.gradle.kts)

---

## 📌 Função e Propósito

Durante capturas prolongadas de foto e vídeo — como **astrofotografia**, **timelapses**, **gravações estáticas em tripé** ou **capturas sequenciais via disparador Bluetooth** no **OpenCamera** — o Android exige que a atividade da câmera permaneça aberta em primeiro plano. Se o botão *Power* do aparelho for pressionado, o sistema operacional coloca a câmera em pausa (`onPause()`), encerrando a gravação ou desconectando o visor.

Manter a tela ligada com os elementos estáticos da interface da câmera por dezenas de minutos ou horas provoca três problemas críticos em telas **OLED / AMOLED**:
1. **Retenção de Imagem e Burn-In Permanente**: Degradação desigual dos subpixels orgânicos onde ficam os ícones fixos do *viewfinder*.
2. **Aquecimento Térmico do Dispositivo**: A emissão contínua do painel soma calor ao sensor de imagem CMOS, aumentando o ruído térmico em fotos noturnas.
3. **Drenagem Acelerada de Bateria**: O display consome grande parte da carga necessária para longas sessões de captura.

O **OLED Shield** resolve esse problema projetando um **gatilho flutuante discreto** sobre o OpenCamera. Com **1 toque**, ele cobre 100% da área física da tela com **preto puro (`#000000`)** — desligando completamente os pixels do painel OLED — e reduz o brilho de hardware ao **nível mínimo absoluto (`0%`)**, mantendo o **OpenCamera ativo, em foco e respondendo a controles remotos Bluetooth** em segundo plano. Com **1 toque em qualquer lugar da tela**, o brilho original e a visualização da câmera retornam instantaneamente.

---

## ⚙️ Como Funciona

```text
┌───────────────────────────────────────────────────────────────────────────┐
│ 1. MODO GATILHO FLUTUANTE (Standby sobre o OpenCamera)                    │
│    • Bolha flutuante compacta (44dp–68dp) posicionada no canto da tela    │
│    • Opacidade reduzida automaticamente em repouso (ex: 25% após 2,8s)    │
│    • Micro-deslocamento periódico (Pixel Orbit ±2,5dp a cada 15s)         │
│    • Toque simples no ícone ──► Ativa a Cortina Preta imediatamente       │
└───────────────────────────────────────┬───────────────────────────────────┘
                                        │ (1 Toque no Ícone Flutuante)
                                        ▼
┌───────────────────────────────────────────────────────────────────────────┐
│ 2. MODO CORTINA PRETA OLED (0% APL • Brilho Mínimo Absoluto)              │
│    • Janela em breu absoluto (#000000) com Overscan Full-Bleed            │
│    • Brilho da janela forçado para 0.0f + Brilho do Android em 0/255      │
│    • FLAG_KEEP_SCREEN_ON ativo (impede bloqueio do celular e da câmera)   │
│    • FLAG_NOT_FOCUSABLE preservado (controle Bluetooth continua ativo!)   │
│    • 1 Toque em qualquer ponto ──► Restaura brilho e visão em < 16ms      │
└───────────────────────────────────────────────────────────────────────────┘
```

### Práticas Anti-Burn-In Implementadas
- **Desligamento Real de Subpixels (`#000000` Opaco)**: Em painéis OLED/AMOLED, a cor `#000000` corta a corrente elétrica de cada subpixel (R, G, B), resultando em **0.0% de APL (*Average Picture Level*)**.
- **Redução Dupla de Brilho ao Nível Mínimo (`0%`)**:
  - **Nível de Janela (`WindowManager.LayoutParams.screenBrightness = 0.0f`)**: Instrui imediatamente o `DisplayPowerController` do Android a operar o painel no menor nível físico de *backlight*/PWM enquanto a cortina estiver visível.
  - **Nível de Sistema (`Settings.System.SCREEN_BRIGHTNESS = 0`)**: Salva o valor exato de brilho do usuário (`0..255`) e o modo (`Automático` ou `Manual`), força o brilho global para `0` e restaura o estado original exato ao sair da cortina preta.
- **Pass-Through Nativo para Disparadores Bluetooth (`FLAG_NOT_FOCUSABLE`)**:
  - A cortina preta intercepta eventos de toque na tela (`MotionEvent`), mas **não rouba o foco de teclado/janela** da atividade subjacente. Assim, controles remotos Bluetooth de câmera (que enviam `KEYCODE_VOLUME_DOWN`, `KEYCODE_VOLUME_UP` ou `KEYCODE_CAMERA`) continuam disparando fotos diretamente no **OpenCamera** mesmo com a tela totalmente apagada.
- **Pixel Orbit em Curva de Lissajous**:
  - O gatilho flutuante realiza micro-deslocamentos circulares a cada 15 segundos para alternar os subpixels utilizados.
  - Caso o usuário opte pelo modo **Micro-Indicador Orbital** durante a cortina preta, o indicador vermelho-noturno de baixíssima luminância (`#28FF3B30`) salta para uma nova coordenada calculada por equações paramétricas de Lissajous a cada 15 segundos, garantindo que nenhum pixel permaneça aceso de forma estática.

---

## 🛠️ Tecnologias Utilizadas

| Camada | Tecnologia / API | Papel no Projeto |
| :--- | :--- | :--- |
| **Linguagem** | **Kotlin 2.2.10** | Coroutines, `StateFlow`, programação reativa e tipagem segura |
| **Interface Principal** | **Jetpack Compose (Material 3)** | Painel de controle com tema *Darkroom True-Black* (`#000000` / `#0D0D0F`) |
| **Motor de Sobreposição** | **Android `WindowManager` + Custom `View` (`Canvas`)** | Renderização nativa de latência zero (`< 5ms`) sobre o OpenCamera via `TYPE_APPLICATION_OVERLAY` |
| **Serviço Resiliente** | **`ForegroundService` (`specialUse`)** | Mantém o gatilho flutuante e o controle de brilho ativos em segundo plano com ações rápidas na notificação |
| **Controle de Hardware** | **`Settings.System` + `WindowManager.LayoutParams`** | Leitura, redução ao mínimo absoluto (`0`) e restauração *crash-safe* do brilho e modo automático |
| **Persistência Local** | **Jetpack DataStore Preferences + `SharedPreferences`** | Armazenamento reativo de configurações, coordenadas do gatilho e telemetria acumulada |
| **Testes Automatizados** | **Robolectric 4.16.1 + JUnit 4** | Testes locais em JVM validando o controlador de brilho e a ponte de estado em tempo real |
| **CI/CD & Releases** | **GitHub Actions (`.github/workflows/android-ci-release.yml`)** | Compilação automatizada, versionamento semântico (`SemVer`) e publicação de APK/AAB no GitHub Releases |

---

## 🚀 Como Instalar

### Opção 1: Instalar o APK Pronto (Recomendado)
1. Acesse a aba [**Releases**](../../releases) deste repositório no GitHub.
2. Baixe o arquivo **`OLED-Shield-vX.Y.Z-release.apk`** da versão mais recente.
3. Abra o arquivo no seu celular Android e confirme a instalação.

### Opção 2: Compilar a partir do Código-Fonte
Pré-requisitos: **JDK 21** e **Android SDK (API 36)** configurados.

```bash
# 1. Clone o repositório
git clone https://github.com/<seu-usuario>/OLED-Shield.git
cd OLED-Shield

# 2. Copie o arquivo de variáveis de ambiente padrão
cp .env.example .env

# 3. Execute os testes unitários
gradle :app:testDebugUnitTest

# 4. Compile o APK de Debug
gradle :app:assembleDebug
```
O APK gerado estará disponível em `app/build/outputs/apk/debug/app-debug.apk`.

---

## 📖 Como Usar com o OpenCamera (+ Disparador Bluetooth)

### Passo 1: Conceder as Permissões Iniciais
Ao abrir o **OLED Shield**, na seção **Permissões de Hardware & Sistema**:
1. Toque em **Autorizar** em **Sobreposição de Tela (Obrigatório)** e ative a chave para permitir que o OLED Shield desenhe o gatilho flutuante sobre outros apps.
2. Toque em **Autorizar** em **Controle de Brilho Mínimo (Recomendado)** para permitir que o app reduza o brilho do sistema para `0/255` e o restaure automaticamente.

### Passo 2: Dica de Ouro no OpenCamera (Modo Imersivo + Bluetooth)
Para que os botões inferiores de navegação do Android também fiquem ocultos dentro do OpenCamera enquanto seu controle Bluetooth funciona:
1. No **OpenCamera**, abra **Configurações (⚙️) ➔ Na tela GUI (On screen GUI) ➔ Modo Imersivo (Immersive mode)**.
2. Selecione **"Ocultar tudo" (*Hide everything*)** ou **"Ocultar botões de navegação virtuais"**.
3. Caso utilize um **controle remoto Bluetooth**, em **Configurações ➔ Mais controles de câmera ➔ Teclas de volume**, certifique-se de que está configurado como **"Tirar foto (ou iniciar/parar vídeo)"**.

### Passo 3: Iniciar a Sessão Protegida
1. No **OLED Shield**, toque no botão **"ABRIR OPENCAMERA + ESCUDO"** (ou em **"ATIVAR ESCUDO FLUTUANTE"**).
2. O ícone circular vermelho-noturno aparecerá no canto escolhido (você pode arrastá-lo livremente para qualquer posição).
3. Enquadre sua cena no OpenCamera e toque **1 vez no ícone flutuante** para apagar a tela completamente (`#000000` e brilho `0%`).
4. Dispare fotos pelo seu **botão Bluetooth** normalmente com a tela apagada.
5. Para voltar a ver a tela instantaneamente, basta **tocar 1 vez em qualquer lugar da tela** (ou 2 vezes rápidas, se você tiver ativado o modo *Toque Duplo* no painel de calibração).

---

## 📚 Documentação Técnica Detalhada (Wiki)

A documentação técnica completa da arquitetura e do funcionamento interno ponto a ponto está disponível no diretório [`/wiki`](wiki/Home.md):

- [**Página Inicial da Wiki — Visão Geral e Física do OLED**](wiki/Home.md)
- [**01. Arquitetura e Fluxo de Dados Reativo**](wiki/01-Arquitetura-e-Fluxo-de-Dados.md)
- [**02. Motor de Sobreposição, WindowManager e Pass-Through Bluetooth**](wiki/02-Motor-de-Sobreposicao-e-WindowManager.md)
- [**03. Views Nativas em Canvas, Física de Toque e Algoritmos Anti-Burn-In**](wiki/03-Views-Nativas-Canvas-e-Anti-Burn-In.md)
- [**04. Controle de Brilho em Duplo Estágio e Recuperação Crash-Safe**](wiki/04-Controle-de-Brilho-e-Recuperacao-de-Falhas.md)
- [**05. Interface Jetpack Compose, Ciclo de Vida e Modo Imersivo**](wiki/05-Interface-Jetpack-Compose-e-Modo-Imersivo.md)
- [**06. Pipeline CI/CD, Versionamento Semântico e Releases no GitHub Actions**](wiki/06-CI-CD-Versionamento-SemVer-e-Releases.md)
