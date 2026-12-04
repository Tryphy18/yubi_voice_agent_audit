JAVAC ?= javac
JAVA  ?= java
OUT   := out
MAIN  := $(wildcard src/main/java/voiceaudit/*.java)
TEST  := $(wildcard src/test/java/voiceaudit/*.java)

.PHONY: build run test bench clean docker

build:
	@mkdir -p $(OUT) && $(JAVAC) -Xlint:all -d $(OUT) $(MAIN) $(TEST)

# ONE COMMAND: generate sample calls, audit, verify invariants, print report (~10 s)
run: build
	$(JAVA) -cp $(OUT) voiceaudit.Main run --calls 20000

test: build
	$(JAVA) -cp $(OUT) voiceaudit.AllTests

# 100,000 calls == one day of production volume
bench: build
	$(JAVA) -cp $(OUT) voiceaudit.Main run --calls 100000

clean:
	rm -rf $(OUT)

docker:
	docker build -t voiceaudit . && docker run --rm voiceaudit
