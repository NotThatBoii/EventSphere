@echo off
setlocal
pushd "%~dp0" || exit /b 1
where mvn.cmd >nul 2>&1
if errorlevel 1 (
  echo Install Apache Maven 3.9+ and add its bin folder to PATH. See README.md.
  pause
  popd
  exit /b 1
)
call mvn.cmd compile javafx:run
set "launchResult=%ERRORLEVEL%"
if not "%launchResult%"=="0" (
  echo EventSphere could not start. Check the Maven output above and the JDK 21 setup in README.md.
  pause
)
popd
exit /b %launchResult%
