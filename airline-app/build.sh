#!/bin/sh
set -e
mkdir -p out lib
javac -Xlint:-serial -d out $(find src -name '*.java')
echo "Built into ./out  (put the MySQL Connector/J jar in ./lib)"
