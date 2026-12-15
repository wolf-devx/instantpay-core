@echo off
:: Maven Wrapper Script for Windows

set "SCRIPT_DIR=%~dp0"
set "WRAPPER_JAR=%SCRIPT_DIR%.mvn\wrapper\maven-wrapper.jar"
set "WRAPPER_PROPERTIES=%SCRIPT_DIR%.mvn\wrapper\maven-wrapper.properties"

:: Check if wrapper jar exists
if not exist "%WRAPPER_JAR%" (
    echo Downloading Maven Wrapper...
    for /f "tokens=2 delims==" %%A in ('findstr "wrapperUrl" "%WRAPPER_PROPERTIES%"') do set "WRAPPER_URL=%%A"
    curl -L -o "%WRAPPER_JAR%" "%WRAPPER_URL%"
)

:: Execute Maven Wrapper
java -Dmaven.multiModuleProjectDirectory=. -jar "%WRAPPER_JAR%" %*