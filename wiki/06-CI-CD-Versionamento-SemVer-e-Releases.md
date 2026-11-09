# 06. Pipeline CI/CD, Versionamento Semântico e Releases no GitHub Actions

Arquivos principais:
- `.github/workflows/android-ci-release.yml`
- `app/build.gradle.kts`
- `VERSION`

O projeto conta com uma esteira completa de Integração Contínua e Entrega Contínua (**CI/CD**) no GitHub Actions que automatiza os testes unitários, a compilação de múltiplos artefatos (`APK Debug`, `APK Release` e `AAB Release`), o cálculo de **Versionamento Semântico (`SemVer`)** e a publicação de **GitHub Releases**.

---

## 1. Injeção Dinâmica de Versão no Gradle (`app/build.gradle.kts`)

No bloco `defaultConfig` do `app/build.gradle.kts`, os campos `versionCode` (inteiro incremental exigido pelo Android/Google Play) e `versionName` (string legível exibida ao usuário) são resolvidos dinamicamente em tempo de compilação:

```kotlin
versionCode =
  (System.getenv("VERSION_CODE")?.toIntOrNull())
    ?: (project.findProperty("versionCode")?.toString()?.toIntOrNull())
    ?: 1
versionName =
  System.getenv("VERSION_NAME")?.takeIf { it.isNotBlank() }
    ?: (project.findProperty("versionName")?.toString()?.takeIf { it.isNotBlank() })
    ?: "1.0.0"
```

Isso permite três formas de compilação sem alterar o código-fonte:
1. **Via Variáveis de Ambiente (`VERSION_CODE` / `VERSION_NAME`)**: Usado pelo GitHub Actions.
2. **Via Parâmetros de Linha de Comando (`-PversionCode=... -PversionName=...`)**: Usado em builds manuais via CLI.
3. **Fallback Local (`1` e `"1.0.0"`)**: Usado quando compilado localmente no Android Studio ou AI Studio sem parâmetros extras.

---

## 2. Gatilhos do Workflow (`.github/workflows/android-ci-release.yml`)

O workflow é acionado em quatro cenários:
1. **`push` nas branches `main` ou `master`**: Compila, testa, incrementa a versão automaticamente com base nos commits e publica uma nova Release.
2. **`push` de tags `v*.*.*`**: Publica uma Release correspondente exatamente à tag enviada.
3. **`pull_request` para `main` ou `master`**: Executa a validação de testes e compilação dos APKs/AABs (anexando-os nos *Artifacts* da execução), mas **pula** a etapa de criação de Release (`if: github.event_name != 'pull_request'`).
4. **`workflow_dispatch` (Acionamento Manual pela interface do GitHub)**: Permite escolher manualmente o tipo de incremento (`patch`, `minor`, `major` ou `custom`), informar uma versão específica (ex: `2.0.0`) e definir se é uma *Pre-release*.

---

## 3. Algoritmo de Cálculo de Versionamento Semântico (Step `semver`)

O passo `Calculate Semantic Version` determina `VERSION_NAME` e `VERSION_CODE` seguindo a especificação **SemVer (`MAJOR.MINOR.PATCH`)**:

1. **Cálculo do `VERSION_CODE`**:
   - Soma `100` ao número sequencial de execução do GitHub Actions (`VERSION_CODE=$((100 + github.run_number))`).
   - Como `github.run_number` cresce monotonicamente a cada execução do workflow, o Android sempre reconhece o novo APK/AAB como uma atualização válida sobre versões anteriores.
2. **Descoberta da Última Tag Git**:
   - Executa `git tag --list 'v[0-9]*.[0-9]*.[0-9]*' --sort=-v:refname | head -n 1` para localizar a última versão publicada no repositório.
   - Se ainda não existir nenhuma tag no repositório, utiliza a versão base definida no arquivo `VERSION` (`1.0.0`) para o primeiro lançamento.
3. **Análise Automática de Commits (*Conventional Commits*)**:
   - Quando já existe uma tag anterior (ex: `v1.0.0`), o script analisa as mensagens de commit entre `${LATEST_TAG}..HEAD`:
     - Se algum commit começar com `BREAKING CHANGE`, `major:` ou contiver `!:`: incrementa o **MAJOR** (`2.0.0`).
     - Se algum commit começar com `feat:` ou `feat(...)`: incrementa o **MINOR** (`1.1.0`).
     - Para quaisquer outros commits (`fix:`, `chore:`, `docs:`, etc.): incrementa o **PATCH** (`1.0.1`).

---

## 4. Preparação de Ambiente e Assinatura Criptográfica (Keystores)

Para que o workflow funcione imediatamente em qualquer repositório GitHub (mesmo antes de o desenvolvedor configurar *Secrets* personalizados), o passo `Prepare .env and Android Signing Keystores` executa:

1. **Geração do `.env`**: Como o arquivo `.env` está no `.gitignore` por segurança, o script copia `.env.example` para `.env` caso não exista, satisfazendo o `secrets-gradle-plugin`.
2. **Geração do `debug.keystore`**: Caso não exista no checkout, gera um keystore padrão de debug via `keytool` (`RSA 2048 bits`).
3. **Configuração do Keystore de Release (`my-upload-key.jks`)**:
   - **Com GitHub Secrets configurados**: Se o repositório possuir o secret `KEYSTORE_BASE64`, decodifica o arquivo binário `.jks` e utiliza `STORE_PASSWORD` e `KEY_PASSWORD`.
   - **Modo Zero-Config (Fallback Automático)**: Se `KEYSTORE_BASE64` estiver vazio, gera automaticamente uma chave `my-upload-key.jks` válida via `keytool` com o alias `upload`, garantindo que a compilação de `assembleRelease` e `bundleRelease` nunca falhe por ausência de certificado.

---

## 5. Testes, Empacotamento e Checksums SHA-256

1. **Ambiente Java 21 + Gradle 9.3.1**:
   - O workflow provisiona o **Eclipse Temurin JDK 21** (`actions/setup-java@v4`), exigido pelo sandbox do **Robolectric 4.16.1** para APIs modernas do Android (`DefaultSdkProvider`), e o **Gradle 9.3.1** (`gradle/actions/setup-gradle@v4`).
2. **Execução dos Testes**:
   - Roda `gradle :app:testDebugUnitTest`, validando o `ExampleRobolectricTest` (verificação de recursos, ciclo completo de redução e restauração do `BrightnessController` e transições de estado do `OledRuntimeBridge`).
3. **Padronização de Nomes e Checksums (`dist/`)**:
   - Os binários compilados são copiados para a pasta `dist/` com a versão embutida no nome do arquivo:
     - `OLED-Shield-vX.Y.Z-release.apk`
     - `OLED-Shield-vX.Y.Z-debug.apk`
     - `OLED-Shield-vX.Y.Z-release.aab`
   - O utilitário `sha256sum` gera o arquivo `SHA256SUMS.txt` para verificação de integridade dos pacotes baixados.
4. **Publicação da Release (`softprops/action-gh-release@v2`)**:
   - Monta automaticamente o arquivo `RELEASE_NOTES.md` contendo a tabela de pacotes, a lista de commits (`git log`) desde a última tag e o bloco de hashes SHA-256, criando a tag Git e anexando os quatro arquivos na página de **Releases** do repositório.
