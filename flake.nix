{
  description = "PBM development shell: JDK 21 and the Android SDK the build needs";

  inputs.nixpkgs.url = "github:NixOS/nixpkgs/nixos-unstable";

  outputs =
    { self, nixpkgs }:
    let
      eachSystem = nixpkgs.lib.genAttrs nixpkgs.lib.systems.flakeExposed;
      pkgsFor =
        system:
        import nixpkgs {
          inherit system;
          # The Android SDK is unfree and needs its license accepted.
          config = {
            allowUnfree = true;
            android_sdk.accept_license = true;
          };
        };
    in
    {
      devShells = eachSystem (
        system:
        let
          pkgs = pkgsFor system;
          buildToolsVersion = "36.0.0";
          android = pkgs.androidenv.composeAndroidPackages {
            platformVersions = [ "37.2" ]; # compileSdk 37, compileSdkMinor 2
            buildToolsVersions = [ buildToolsVersion ];
            includeEmulator = false;
            includeSystemImages = false;
            includeNDK = false;
          };
          sdk = "${android.androidsdk}/libexec/android-sdk";
        in
        {
          default = pkgs.mkShell {
            packages = [
              pkgs.jdk21
              android.androidsdk # also puts adb on PATH
            ];
            JAVA_HOME = pkgs.jdk21.home;
            ANDROID_HOME = sdk;
            ANDROID_SDK_ROOT = sdk;
            # Use the Nix-patched aapt2 instead of the one Gradle downloads, which can't run on NixOS.
            GRADLE_OPTS = "-Dorg.gradle.project.android.aapt2FromMavenOverride=${sdk}/build-tools/${buildToolsVersion}/aapt2";
          };
        }
      );
    };
}
