# Mask53

Cliente VPN Android inspirado no **Bitmask** com suporte a **UDP porta 53**, **Escudo DNS (UDP:53 / DoH)**, **Túnel IPv4 completo com framing M5 e AES-256-GCM opcional**, descoberta de provedores **LEAP / EIP** e **Split Tunneling** por aplicativo.

## APK pronto para baixar

O APK compilado já está salvo diretamente em:

- **`apk/Mask53-debug.apk`**

## Build automático pelo GitHub Actions

O workflow `.github/workflows/build-apk.yml` também compila o projeto automaticamente e publica o artefato **`Mask53-debug-apk`** na aba **Actions** do GitHub a cada push.

## Como compilar localmente

```bash
./gradlew :app:assembleDebug
```
