`zzz-remove-clang.xml` 会从 manifest **删掉** `prebuilts/clang/host/linux-x86`。
只在 repo 的 partial-clone 把 clang 下坏时使用，用完要自行完整 clone clang。
默认不要拷进 `.repo/local_manifests/`。
