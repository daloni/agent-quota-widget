# Agent Quota Widget

[![Compilación](https://github.com/daloni/agent-quota-widget/actions/workflows/ci.yml/badge.svg)](https://github.com/daloni/agent-quota-widget/actions/workflows/ci.yml)
[![Última versión](https://img.shields.io/github/v/release/daloni/agent-quota-widget)](https://github.com/daloni/agent-quota-widget/releases/latest)
[Read in English](README.md)

Consulta las cuotas de tus suscripciones de Claude Code y OpenAI Codex en la pantalla de inicio de Android. El widget muestra lo que te queda, cuándo se restablece cada ventana y los límites por modelo cuando están disponibles. Amplíalo para ver más ventanas.

## Inicio rápido

1. **Instala la app.** En Android 8.0 o posterior, descarga y abre el APK de [GitHub Releases](https://github.com/daloni/agent-quota-widget/releases/latest). Si Android lo pide, permite que la app desde la que abriste el APK instale aplicaciones. Para recibir actualizaciones automáticas desde GitHub Releases, añade el [repositorio](https://github.com/daloni/agent-quota-widget) a [Obtainium](https://obtainium.imranr.dev/).
2. **Configura el recolector en el Mac.** Ejecuta el instalador en Terminal. Incluye Java para Mac con Apple Silicon o Intel e inicia `aqw-collector setup`. El asistente comprueba tus credenciales, te ayuda a elegir un destino, muestra el QR, publica la primera instantánea y programa actualizaciones cada 10 minutos mientras tengas la sesión iniciada.

   ```sh
   curl -fsSL https://raw.githubusercontent.com/daloni/agent-quota-widget/main/scripts/install-collector.sh | bash
   ```

   **¿Por qué un token de GitHub?** El Mac y el móvil no se comunican directamente. Por defecto, el recolector sube una instantánea cifrada a un Gist secreto de tu cuenta de GitHub y el móvil la descarga de ahí. `setup` muestra un enlace que ya marca solo el permiso `gist` ([crear token](https://github.com/settings/tokens/new?scopes=gist&description=aqw-collector)); pégalo cuando lo pida (no se verá al escribir). El token se queda en el Llavero de tu Mac. Si prefieres no usar GitHub, elige **ntfy** en `setup` (no necesita cuenta).

3. **Empareja y añade el widget.** Abre Agent Quota y elige **Conectar con el Mac (recomendado)** → **Escanear QR**. También puedes pegar el enlace `aqw://pair` que muestra `setup`. Pulsa **Save collector** y luego **Añadir widget** si aparece. Si no, mantén pulsada la pantalla de inicio, abre **Widgets** y añade **Agent Quota**.

## Modo directo (sin Mac)

Elige **Modo directo (sin Mac)** y selecciona un agente. Para Claude, inicia sesión con **Sign in with Claude** o importa un JSON de credenciales compatible. Para Codex, importa las credenciales de tu suscripción de ChatGPT o introduce el token de acceso y, opcionalmente, el ID de cuenta. El modo de solo lectura usa el token de Codex hasta que caduque. Elige **Take ownership** únicamente con credenciales independientes reservadas para el móvil. Renovar un token de actualización copiado puede invalidar la sesión de la CLI. Guarda los cambios y añade el widget desde el launcher.

## Privacidad y seguridad

- En modo recolector, el Mac publica los porcentajes de cuota, los reinicios y los estados relacionados. Los tokens de los agentes se usan desde el Mac para autenticar peticiones a sus proveedores. La app y el destino de las instantáneas nunca los reciben. El token de escritura de Gist se guarda en el Mac y solo se envía a GitHub.
- Gist y ntfy requieren instantáneas cifradas con AES-256-GCM. Un Gist secreto no aparece en los listados y cualquiera que conozca su ID puede obtener los datos cifrados. No compartas el QR ni el enlace de emparejado, ya que contienen la clave de descifrado.
- En modo directo, Android guarda las credenciales cifradas con una clave protegida por Android Keystore.
- Este proyecto independiente utiliza APIs de consumo no oficiales que pueden cambiar o dejar de funcionar. No está afiliado a Anthropic ni a OpenAI.

## Solución de problemas

- **El escáner QR no está disponible** · Pega el enlace de emparejado en la app. En el Mac, `aqw-collector pair --uri-only` vuelve a mostrarlo.
- **Faltan cuotas o están desactualizadas** · Ejecuta `aqw-collector doctor` y luego `aqw-collector once`. Abre la CLI del agente para renovar las credenciales prestadas. Para Claude, `aqw-collector login claude` crea una sesión independiente.
- **No aparece el comando** · Añade `~/.local/bin` al PATH o ejecuta `~/.local/bin/aqw-collector` directamente.
- Consulta la [guía del recolector](docs/COLLECTOR.md) para conocer otros destinos, consultar los logs y desinstalarlo.

## Desarrollo

Usa Java 21, Android SDK Platform 36 y Build Tools 36.0.0. Define `ANDROID_HOME` o añade `sdk.dir` a tu archivo local `local.properties`.

```sh
./gradlew build :app:assembleDebug :app:assembleRelease :collector:shadowJar
adb install -r app/build/outputs/apk/debug/app-debug.apk
```

Consulta la [lista para añadir un agente](docs/ARCHITECTURE.md#51-how-to-add-a-new-agent-checklist), la [guía de contribución](CONTRIBUTING.md) y la [guía de publicación](docs/RELEASING.md).

[Licencia MIT](LICENSE)
