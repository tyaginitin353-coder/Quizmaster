#!/usr/bin/env bash
set -e
echo "Starting QuizCraft Server (Review 2)..."
mkdir -p out
javac -d out src/QuizCraftServer.java
java -cp out QuizCraftServer
