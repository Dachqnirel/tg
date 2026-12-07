# Telegram Web K со «сторожем» (guard.patch):
#  - запросы глобального поиска, поиска стикеров/GIF, inline-ботов,
#    мини-приложений, похожих каналов и историй не уходят на сервер;
#  - «показывать 18+» всегда выключено, помеченное сервером не раскрыть;
#  - каждая картинка/видео/стикер проверяется нейросетью NSFWJS
#    (работает локально), неприемлемое не показывается.
# Обновить: поменять rev и хеши (nix build покажет новые).
{
  stdenv,
  fetchFromGitHub,
  fetchPnpmDeps,
  pnpmConfigHook,
  pnpm_11,
  nodejs_24,
}:

stdenv.mkDerivation (finalAttrs: {
  pname = "telegram-guard";
  version = "0-unstable-2026-12-04";

  src = fetchFromGitHub {
    owner = "morethanwords";
    repo = "tweb";
    rev = "fde1555797589ced77f0ef29f01299f0449041b8";
    hash = "sha256-hzmzhyskJPKOa7XpeR9ZxbjRk8ikGl6FK6Fr4voaZ+o=";
  };

  patches = [ ./guard.patch ];

  pnpmDeps = fetchPnpmDeps {
    inherit (finalAttrs) pname version src patches;
    pnpm = pnpm_11;
    fetcherVersion = 5;
    hash = "sha256-iWa1i+pW2XxGuo4bD9ugJGGJ89WYtr+2awHT9DK4mMM=";
  };

  nativeBuildInputs = [
    nodejs_24
    pnpm_11
    pnpmConfigHook
  ];

  buildPhase = ''
    runHook preBuild
    node node_modules/vite/bin/vite.js build
    runHook postBuild
  '';

  installPhase = ''
    runHook preInstall
    # как upstream build.js: статика из public/ (иконки, шрифты, wasm),
    # поверх — свежая сборка из dist/
    mkdir -p $out
    cp -r public/. $out/
    cp -r dist/. $out/
    find $out -name '*.map' -delete
    # тема системы: /guard-theme.js и /guard-theme.css отдаёт nginx (modules/guard/telegram.nix)
    substituteInPlace $out/index.html --replace-fail '<head>' \
      '<head><script src="guard-theme.js"></script><link rel="stylesheet" href="guard-theme.css">'
    runHook postInstall
  '';
})
