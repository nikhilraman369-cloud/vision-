# What Jarvis is built with

The language model in `app/src/main/assets/brain.onnx` was trained for Jarvis (see `tools/brain`). It started from, and
learned from, other people's work:

| Work | By | Licence | Used for |
|---|---|---|---|
| [all-MiniLM-L6-v2](https://huggingface.co/sentence-transformers/all-MiniLM-L6-v2) | sentence-transformers, from Microsoft's MiniLM | Apache License 2.0 | The starting point of the model, and its word list (`vocab.txt`). Changed: new output layers, further training, 8-bit weights. |
| [MASSIVE 1.1](https://github.com/alexa/massive), English part | Copyright Amazon.com Inc. or its affiliates | [Creative Commons Attribution 4.0](https://creativecommons.org/licenses/by/4.0/) | Part of the training and test sentences. Changed: relabelled to Jarvis's own actions. MASSIVE is based on [SLURP](https://github.com/pswietojanski/slurp) by Bastianelli, Vanzo, Swietojanski and Rieser. |
| [ONNX Runtime](https://onnxruntime.ai) | Microsoft Corporation | MIT License | Runs the model on the phone. |
| [Kotlin](https://kotlinlang.org) and [kotlinx.serialization](https://github.com/Kotlin/kotlinx.serialization) | JetBrains | Apache License 2.0 | The language Jarvis is written in, and its settings files. |
| [Commons Codec](https://commons.apache.org/proper/commons-codec/) | The Apache Software Foundation | Apache License 2.0 | Matches names that were heard slightly wrong. |

MASSIVE: J. FitzGerald et al., "MASSIVE: A 1M-Example Multilingual Natural Language Understanding Dataset with 51
Typologically-Diverse Languages", 2022. SLURP: E. Bastianelli et al., "SLURP: A Spoken Language Understanding Resource
Package", EMNLP 2020.
