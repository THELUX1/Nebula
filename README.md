# Nébula — App Nativa de Android (Kotlin + Jetpack Compose)

Proyecto nativo completo de **Nébula Biblioteca** preparado para compilar el APK directamente en **GitHub Actions** o abrir en **Android Studio**.

## 1. Dónde poner tus avatares manualmente
Coloca tus imágenes PNG en esta ruta exacta antes de subir el proyecto a GitHub:

```
app/src/main/assets/avatars/
  ├── avatar_01.png
  ├── avatar_02.png
  ├── avatar_03.png
  ├── avatar_04.png
  ├── avatar_05.png
  ├── avatar_06.png
  ├── avatar_07.png
  └── avatar_08.png
```

## 2. Cómo compilar el APK en GitHub
1. Sube este proyecto a tu repositorio en GitHub (asegúrate de incluir la carpeta `.github/workflows/build-apk.yml`).
2. Ve a la pestaña **Actions** de tu repositorio en GitHub.
3. Ejecuta o espera a que termine el workflow **Build Nebula Android APK**.
4. Descarga el artefacto **`nebula-android-apk`** que contiene el archivo `app-release.apk` optimizado y listo para instalar en Android.
