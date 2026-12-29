# F011 - Move Core documentation to a module readme

## Instructions

Currently the documentation of the core module in [./langgraph4j-core] is not in module `README.md` but in `src/site/mkdocs/core/core-library.md`

I want that you move the content of `src/site/mkdocs/core/core-library.md` to the module `README.md` file.

I want that all the other markdown files in `src/site/mkdocs/core/` must be moved in core module adding a paragraph to README.md including them with a brief description

After complete update `./site.sh` and github action workflow `.github/workflows/deploy-site.yml` so they can copy the documentation from the core module to the `src/site/mkdocs/core` directory.

