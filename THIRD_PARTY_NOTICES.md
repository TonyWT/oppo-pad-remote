# Third-party dependencies and acknowledgements

The [MIT license](LICENSE) applies to the original source in this repository. Downstream builders should check the terms and preserve the notices of the dependencies that they distribute.

| Component | Role | Source and terms |
| --- | --- | --- |
| Shizuku API 13.1.5 | Client library for the separately installed Shizuku manager | [Shizuku-API MIT license](https://github.com/RikkaApps/Shizuku-API/blob/master/LICENSE) |
| sherpa-onnx 1.13.2 | Android inference runtime | [Upstream release](https://github.com/k2-fsa/sherpa-onnx/releases/tag/v1.13.2), [Apache 2.0 license](https://github.com/k2-fsa/sherpa-onnx/blob/v1.13.2/LICENSE) |
| ONNX Runtime | Native inference dependency carried by the sherpa-onnx AAR | [ONNX Runtime license](https://github.com/microsoft/onnxruntime/blob/main/LICENSE), [upstream third-party notices](https://github.com/microsoft/onnxruntime/blob/main/ThirdPartyNotices.txt) |
| SenseVoice INT8 | Pinned offline speech-recognition model and tokens | [Model repository and its terms](https://huggingface.co/csukuangfj/sherpa-onnx-sense-voice-zh-en-ja-ko-yue-2024-07-17/blob/2365baeacb507f821a0c8120fcee3d484dba7a07/LICENSE), [SenseVoice upstream](https://github.com/QwenAudio/SenseVoice) |
| Kotlin standard library | Runtime dependency of the speech library | [Kotlin license](https://github.com/JetBrains/kotlin/blob/master/license/LICENSE.txt) |
| Gradle Wrapper | Build bootstrap | [Gradle license](https://github.com/gradle/gradle/blob/v8.13.0/LICENSE) |

Thanks to [HZDavy/MoteDeck](https://github.com/HZDavy/MoteDeck/) for the Windows remote-control and dictation workflow, and for the README structure that inspired this guide. MoteDeck is a separate project with its own license.
