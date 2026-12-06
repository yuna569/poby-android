# poby Android 핵심 로직

가이드 메타데이터 계산, 실시간 촬영 가이드, 자동 촬영 후보의 품질 판정과 선정을 담은 Kotlin/JVM 모듈입니다.

JDK 17 환경에서 `./gradlew test`를 실행합니다. 소스 기준은 Android `demo`의 커밋 `5a615ac83c9b077e8347cd3ab198ef9cc5866c15`입니다.

기준 커밋의 `rollComparison_wrapsFullTurnAndIncludesToleranceBoundary` 테스트는 180°를 넘는 입력에 대해 매칭을 기대하지만, 기준 로직은 해당 값을 판정에서 제외합니다. 분리본은 기준 커밋의 판정과 테스트를 그대로 포함합니다.
