@echo off
if not exist out mkdir out
if not exist lib mkdir lib
dir /s /b src\*.java > sources.txt
javac -Xlint:-serial -d out @sources.txt
del sources.txt
echo Built into out  (put the MySQL Connector/J jar in lib)
