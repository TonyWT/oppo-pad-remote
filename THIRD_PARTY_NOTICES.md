# Third-party dependencies and acknowledgements

The [MIT license](LICENSE) applies to the original source in this repository. Downstream builders should check the terms and preserve the notices of the dependencies that they distribute.

The APK includes [license and attribution files](app/src/main/assets/licenses) for the bundled components.

| Component | Role | Source and terms |
| --- | --- | --- |
| Shizuku API 13.1.5 | Client library for the separately installed Shizuku manager | [Shizuku-API MIT license](https://github.com/RikkaApps/Shizuku-API/blob/master/LICENSE) |
| sherpa-onnx 1.13.2 | Android inference runtime | [Upstream release](https://github.com/k2-fsa/sherpa-onnx/releases/tag/v1.13.2), [Apache 2.0 license](https://github.com/k2-fsa/sherpa-onnx/blob/v1.13.2/LICENSE) |
| ONNX Runtime 1.24.3 | Native inference dependency carried by the sherpa-onnx AAR | [ONNX Runtime license](https://github.com/microsoft/onnxruntime/blob/v1.24.3/LICENSE), [upstream third-party notices](https://github.com/microsoft/onnxruntime/blob/v1.24.3/ThirdPartyNotices.txt) |
| SenseVoiceSmall INT8 | Offline model by the FunASR team at Alibaba Group, converted to ONNX by csukuangfj | [SenseVoice upstream](https://github.com/QwenAudio/SenseVoice), [pinned ONNX conversion](https://huggingface.co/csukuangfj/sherpa-onnx-sense-voice-zh-en-ja-ko-yue-2024-07-17/tree/2365baeacb507f821a0c8120fcee3d484dba7a07), [FunASR model license](https://github.com/modelscope/FunASR/blob/main/MODEL_LICENSE) |
| Kotlin standard library 2.2.10 | Runtime dependency of the speech library | [Kotlin license](https://github.com/JetBrains/kotlin/blob/v2.2.10/license/LICENSE.txt) |
| Gradle Wrapper | Build bootstrap | [Gradle license](https://github.com/gradle/gradle/blob/v8.13.0/LICENSE) |

Thanks to [HZDavy/MoteDeck](https://github.com/HZDavy/MoteDeck/) for the Windows remote-control and dictation workflow, and for the README structure that inspired this guide. MoteDeck is a separate project with its own license.
