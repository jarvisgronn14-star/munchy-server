MUNCHYSMP UPGRADE PROJECT 2.0.0

This ZIP is arranged for your existing GitHub repository layout:
- .github/workflows/build.yml (at repository root)
- MunchySMP/pom.xml and MunchySMP/src/... (inside MunchySMP folder)

Upload/replace these files in your repository, keeping that exact folder layout.
Then open GitHub -> Actions -> Build MunchySMP Core -> latest run. When it succeeds,
download the MunchySMP-Core-2.0.0 artifact ZIP. Extract the JAR and upload it to
Falix while the server is stopped. Back up the old JAR and plugins/MunchySMP data first.

IMPORTANT: This is source code, not a prebuilt JAR. Maven was unavailable in the
preparation environment, so this project has NOT been compiled or tested here.
Read MunchySMP/README.md and MunchySMP/ANTICHEAT-SETUP.md for implemented features,
known limitations and the recommended GrimAC/Paper anti-xray setup.
