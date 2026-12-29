#!/bin/bash

MODE="${1:-run}"
case "$MODE" in
  run|deploy) ;;
  *) echo "Usage: $0 [run|deploy]" >&2; exit 1 ;;
esac

# Build sites and stage results
mvn site:site site:stage -T1 -o
# Build sites and stage results (run locally)
#mvn site:site site:stage -T1 -o -fn

# Run site staging 
# mvn -B site:run -DworkingDirectory=target/staging

mkdir -p target/mkdocs
cp -R src/site/mkdocs/. target/mkdocs/
cp how-tos/*.ipynb target/mkdocs/how-tos
cp -r target/staging/apidocs target/mkdocs/apidocs

# Copy documentations from project modules
bash site-copy-docs.sh || exit 1


source .docsenv/bin/activate

case "$MODE" in
  run)
    mkdocs build ; mkdocs serve
    ;;
  deploy)
    mike deploy --push --update-aliases 1.9 main
    ;;
esac
