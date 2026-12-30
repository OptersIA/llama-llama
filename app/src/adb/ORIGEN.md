# Código de terceros para la conexión propia

Permite que la app se vincule con la Depuración inalámbrica del mismo teléfono, sin otra app.

- `io/github/muntashirakon/adb`: libadb-android 3.1.1 de Muntashir Al-Islam (GPL-3.0-or-later **o** Apache-2.0; aquí se usa
  con Apache-2.0), tomado de JemRec (commit 3d76cd2d, Apache-2.0), que le corrigió la espera al abrir un canal.
  Cambios de aquí: se quitaron `AbsAdbConnectionManager`, `LocalServices`, `PRNGFixes` y `android/*`; se cambió BouncyCastle
  por la criptografía de Android en `PairingAuthCtx` y `AndroidPubkey`; `AdbStream` ya no se queda esperando cuando la
  respuesta y el cierre llegan juntos, y cerrar la conexión o vincular tienen un límite de tiempo.
- `io/github/muntashirakon/crypto`: spake2-java 3.0.0 (commit 39dc3b80), versión en Java puro, sin cambios.
  **LGPL-3.0**: su código y su licencia se entregan con la app, en este mismo repositorio.

Las licencias completas están en `app/src/main/assets/licencias`.
