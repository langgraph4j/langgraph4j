#!/bin/bash
set -eu

# Copy Core module documentation
# Keep the published core-library URL while using README.md in the module.
dest=target/mkdocs/core
mkdir -p "$dest"
for page in langgraph4j-core/*.md; do
  name=${page##*/}
  if [ "$name" = README.md ]; then
    name=core-library.md
  fi
  sed 's/(README\.md#/(core-library.md#/g' "$page" > "$dest/$name"
done
cp -R langgraph4j-core/images "$dest/"

# Copy PostgresQL Checkpoint Saver docs
rsync -avm \
--include='*/' \
--include='README.md' \
--include='SAVER*.md' \
--exclude='*' \
langgraph4j-postgres-saver/ target/mkdocs/core/postgres-saver/

# Copy SQLite Checkpoint Saver docs
rsync -avm \
--include='*/' \
--include='README.md' \
--include='SAVER*.md' \
--exclude='*' \
langgraph4j-sqlite-saver/ target/mkdocs/core/sqlite-saver/

# Copy MySQL Checkpoint Saver docs
rsync -avm \
--include='*/' \
--include='README.md' \
--include='SAVER*.md' \
--exclude='*' \
langgraph4j-mysql-saver/ target/mkdocs/core/mysql-saver/

# Copy Oracle Checkpoint Saver docs
rsync -avm \
--include='*/' \
--include='README.md' \
--include='SAVER*.md' \
--exclude='*' \
langgraph4j-oracle-saver/ target/mkdocs/core/oracle-saver/

# Copy MongoDB Checkpoint Saver docs
rsync -avm \
--include='*/' \
--include='README.md' \
--include='SAVER*.md' \
--exclude='*' \
langgraph4j-mongodb-saver/ target/mkdocs/core/mongodb-saver/

# Copy Redis Checkpoint Saver docs
rsync -avm \
--include='*/' \
--include='README.md' \
--include='SAVER*.md' \
--exclude='*' \
langgraph4j-redis-saver/ target/mkdocs/core/redis-saver/

# Copy DynamoDB Checkpoint Saver docs
rsync -avm \
--include='*/' \
--include='README.md' \
--include='SAVER*.md' \
--exclude='*' \
langgraph4j-dynamodb-saver/ target/mkdocs/core/dynamodb-saver/

# Copy CockroachDB Checkpoint Saver docs
rsync -avm \
--include='*/' \
--include='README.md' \
--include='SAVER*.md' \
--exclude='*' \
langgraph4j-cockroachdb-saver/ target/mkdocs/core/cockroachdb-saver/

# Copy Hazelcast Checkpoint Saver docs
rsync -avm \
--include='*/' \
--include='README.md' \
--include='SAVER*.md' \
--exclude='*' \
langgraph4j-hazelcast-saver/ target/mkdocs/core/hazelcast-saver/

# Copy Spring AI docs
rsync -avm \
  --include='*/' \
  --include='README.md' \
  --exclude='*' \
  spring-ai/ target/mkdocs/integrations/spring-ai/

# Copy LangChain4j docs
rsync -avm \
  --include='*/' \
  --include='README.md' \
  --exclude='*' \
  langchain4j/ target/mkdocs/integrations/langchain4j/

# Copy AG-UI docs
rsync -avm \
  --include='*/' \
  --include='README.md' \
  --exclude='*' \
  ag-ui/ target/mkdocs/ag-ui/
