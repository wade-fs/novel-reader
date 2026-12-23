GRADLE   := ./gradlew
GRADLE_FILE := app/build.gradle.kts
APK      := app/build/outputs/apk/release/app-release.apk
VERSION_CODE := $(shell date +%Y%m%d)
VERSION_NAME := $(shell date +%Y.%m.%d)

.PHONY: all version build install

all: version build install

version:
	sed -i -E 's/versionCode = [0-9]+/versionCode = $(VERSION_CODE)/; s/versionName = "[^"]*"/versionName = "$(VERSION_NAME)"/' $(GRADLE_FILE)
	@echo "versionCode=$(VERSION_CODE) versionName=$(VERSION_NAME)"

build:
	$(GRADLE) build assembleRelease

install: build
	adb install -r $(APK)
