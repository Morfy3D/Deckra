<div align="center">
  <img src="assets/images/deckra-logo-transparent.png" alt="DECKRA" width="260">

  <br>

  <img src="https://img.shields.io/badge/DECKRA-SOFTWARE%20%2B%20MOBILE-7157d9?style=for-the-badge" alt="DECKRA Software e Mobile">
  <img src="https://img.shields.io/badge/WINDOWS-2.0.1-315b91?style=for-the-badge&logo=windows" alt="Windows 2.0.1">
  <img src="https://img.shields.io/badge/ANDROID-1.0.3-3ddc84?style=for-the-badge&logo=android&logoColor=white" alt="Android 1.0.3">
  <img src="https://img.shields.io/badge/SOURCE-TAURI%20%7C%20KOTLIN%20%7C%20RUST-24202c?style=for-the-badge" alt="Tauri Kotlin Rust">

  <h1>DECKRA</h1>
  <p><strong>Hardware feito para você.</strong></p>
  <p>Software para PC, aplicativo mobile, firmware e ferramentas de integração.</p>

  <a href="https://raw.githubusercontent.com/Morfy3D/Deckra/main/instalador/DECKRA-Setup.exe"><strong>BAIXAR DECKRA PARA WINDOWS ↗</strong></a>
  &nbsp;·&nbsp;
  <a href="https://raw.githubusercontent.com/Morfy3D/Deckra/main/mobile/DECKRA-Mobile.apk">BAIXAR DECKRA MOBILE</a>
</div>

---

## Sobre o projeto

Este repositório reúne os arquivos do ecossistema **DECKRA** que antes estavam distribuídos entre a branch **Deckra** e a branch **main** do repositório MORFY 3D.

O código-fonte, manifestos de distribuição e binários DECKRA foram transferidos para este repositório. O MORFY 3D não mantém mais as pastas dos aplicativos. Os dois manifestos na branch legada Deckra são mantidos como pontos de compatibilidade para versões já instaladas e apontam para os binários publicados aqui.

## Downloads

| Plataforma | Versão distribuída | Arquivo | Download |
|---|---:|---|---|
| Windows | **2.0.1** | instalador/DECKRA-Setup.exe | [Baixar instalador](https://raw.githubusercontent.com/Morfy3D/Deckra/main/instalador/DECKRA-Setup.exe) |
| Android | **1.0.3 (teste)** | mobile/DECKRA-Mobile.apk | [Baixar APK](https://raw.githubusercontent.com/Morfy3D/Deckra/main/mobile/DECKRA-Mobile.apk) |

Os manifestos em instalador/versao.json e mobile/versao.json registram versão, URL, tamanho, SHA-256 e notas. Atualize tamanho e hash a partir do binário final sempre que substituir um arquivo.

O histórico do instalador Windows está em [instalador/CHANGELOG.txt](instalador/CHANGELOG.txt).

## DECKRA para PC

### Aplicativo distribuído

O instalador Windows 2.0.1 é o aplicativo já distribuído. Seu manifesto está em instalador/versao.json. Essa versão possui histórico em instalador/CHANGELOG.txt.

### Novo código-fonte desktop

O projeto deckra-app/ é um scaffold em **Tauri 2, React, TypeScript e Rust**, versão de protótipo 0.1.0. Ele documenta uma nova direção para o aplicativo desktop e ainda não gera o instalador 2.0.1 distribuído acima. A integração serial ponta a ponta e os testes em hardware real continuam pendentes.

- [README do DECKRA App](deckra-app/README.md)
- [Escopo do produto](deckra-app/docs/PRODUCT_SCOPE.md)
- [Decisões de hardware](deckra-app/docs/HARDWARE_DECISIONS.md)
- [Protocolo USB Serial](deckra-app/docs/PROTOCOL.md)

## DECKRA Mobile e Bridge

deckra-mobile/ contém o aplicativo Android nativo em Kotlin para controlar o software do PC pela rede local. É um projeto de acesso antecipado. A versão distribuída atualmente é a **1.0.3 (versionCode 37)**, publicada como APK de testes com assinatura debug. A distribuição rastreada em mobile/DECKRA-Mobile.apk possui seu próprio manifesto em mobile/versao.json; o workflow atualiza os dois arquivos após uma publicação bem-sucedida.

O Mobile oferece uma sessão de mídia nativa do Android enquanto está conectado ao PC: controles de faixa anterior, Play/Pause e próxima faixa nas notificações e na tela bloqueada, além de busca na reprodução quando a fonte informa duração e suporte a seek. No Android 13 ou superior, o usuário precisa conceder a permissão de notificações para que o player possa aparecer normalmente.

- [Baixar APK DECKRA Mobile 1.0.3](https://raw.githubusercontent.com/Morfy3D/Deckra/main/mobile/DECKRA-Mobile.apk)
- [Release de testes](https://github.com/Morfy3D/Deckra/releases/tag/deckra-mobile-preview)
- Para verificar pelo aplicativo: **Ajustes → Atualizações → Verificar agora**.

**Atenção:** o APK 1.0.3 distribuído pelo manifesto é a versão de compatibilidade atual. APKs de prévia gerados sem a chave estável usam o pacote separado `com.velasmart.deckramobile.preview` e são instalados como outro aplicativo. O atualizador interno só oferece builds release assinadas com a chave estável; a primeira migração de uma instalação antiga assinada com chave debug temporária pode exigir uma reinstalação única.

O diretório deckra-bridge/ preserva o painel e o serviço Windows usados pelo fluxo existente de build do aplicativo Mobile. deckra-app/bridge/ contém a Bridge auxiliar do novo scaffold desktop. São componentes de gerações diferentes.

A implementação simples em deckra-bridge/Program.cs não oferece todos os comandos esperados pelo cliente Android: o comando set_equalizer ainda retorna NotSupportedException. Consulte o [guia do DECKRA Mobile](deckra-mobile/README.md) antes de compilar ou testar essa integração.

- Descoberta local por broadcast UDP na porta 37891.
- WebSocket em ws://IP-DO-PC:37892/.
- Pareamento inicial com PIN de seis dígitos.
- O celular e o PC precisam estar na mesma rede local.
- A comunicação WebSocket não usa TLS. Mantenha a Bridge em uma rede privada confiável e não exponha as portas à internet.

## Firmware

O firmware inicial do novo projeto desktop está em deckra-app/firmware/deckra_controller/. Ele é um scaffold para Arduino Leonardo ou Arduino Micro e ainda precisa ser validado com o hardware real.

O material de referência visual está em [docs/deckra-software-image-prompt.txt](docs/deckra-software-image-prompt.txt).

## Build e distribuição

### DECKRA Mobile e Bridge Windows

O workflow .github/workflows/deckra-mobile-apk.yml compila o APK Android e a Bridge Windows em pushes para main, em pull requests que alteram os componentes relacionados e quando iniciado manualmente. Pull requests executam validação, sem publicar releases. Após um push válido em main, o workflow publica a prévia de testes (sem chave de assinatura estável) ou a build assinada, quando os quatro secrets de assinatura estiverem configurados. Em seguida, atualiza mobile/DECKRA-Mobile.apk e mobile/versao.json com versão, versionCode, tamanho e SHA-256.

Para gerar o APK localmente, use JDK 17, Gradle 8.9 e Android SDK 35:

~~~powershell
gradle -p deckra-mobile assembleDebug
~~~

Para compilar a Bridge existente no Windows, instale o .NET 8 SDK e execute:

~~~powershell
dotnet publish deckra-bridge/dashboard/DeckraBridgeDashboard.csproj -c Release -r win-x64 --self-contained true
dotnet publish deckra-bridge/service/DeckraBridge.Service.csproj -c Release -r win-x64 --self-contained true
~~~

O scaffold desktop em Tauri tem instruções próprias no [README do DECKRA App](deckra-app/README.md). O build desse scaffold não publica nem substitui automaticamente o instalador Windows 2.0.1.

## Estrutura do repositório

~~~text
Deckra/
├── .github/workflows/              # Build Mobile e Bridge Windows
├── assets/images/                  # Marca usada na documentação
├── deckra-app/                     # Novo scaffold desktop, Bridge e firmware
├── deckra-bridge/                  # Painel e serviço Windows do fluxo existente
├── deckra-mobile/                  # Aplicativo Android em Kotlin
├── instalador/                     # Instalador Windows, manifesto e changelog
├── mobile/                         # APK Android distribuído e manifesto
└── README.md
~~~

## Segurança e privacidade

- Não grave tokens, senhas, keystores ou credenciais no repositório.
- O WebSocket atual não usa TLS; mantenha a Bridge em rede privada confiável.
- Não exponha UDP 37891 ou TCP 37892 diretamente à internet.
- Verifique o SHA-256 dos binários conforme os manifestos.
- Confirme placa, pinagem, resistores e drivers antes de conectar hardware.

## Licenças

Este repositório não declara uma licença geral para o código próprio. Dependências, frameworks, ferramentas e fontes de terceiros mantêm seus próprios termos.

---

<div align="center">
  <strong>DECKRA — Hardware feito para você.</strong>
  <br>
  <sub>Uma iniciativa do ecossistema MORFY.</sub>
</div>
