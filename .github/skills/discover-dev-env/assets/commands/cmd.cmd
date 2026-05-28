@echo off
rem Machine-local command adapter for Windows cmd.
rem
rem This file is machine-bound and should not be committed.
rem Keep it thin, explicit, and close to verified repository workflows.

setlocal

if "%~1"=="" goto :eof
if /I "%~1"=="repo_root" goto :repo_root
if /I "%~1"=="setup" goto :setup
if /I "%~1"=="build" goto :build
if /I "%~1"=="test" goto :test
if /I "%~1"=="package" goto :package
if /I "%~1"=="check_all" goto :check_all

echo Unknown command: %~1 1>&2
echo Supported commands: repo_root, setup, build, test, package, check_all 1>&2
exit /b 2

:repo_root
rem Expected location:
rem   <PROJECT_ROOT>\.machine_env\commands\cmd.cmd
for %%I in ("%~dp0..\..") do echo %%~fI
exit /b 0

:setup
echo dev_setup: no machine-local setup configured for cmd 1>&2
exit /b 1

:build
shift
echo dev_build: no machine-local build command configured for cmd 1>&2
exit /b 1

:test
shift
echo dev_test: no machine-local test command configured for cmd 1>&2
exit /b 1

:package
shift
echo dev_package: no machine-local package command configured for cmd 1>&2
exit /b 1

:check_java
where java >nul 2>nul
exit /b %errorlevel%

:check_docker
where docker >nul 2>nul
exit /b %errorlevel%

:check_all
call :repo_root
call :check_java
if errorlevel 1 (
  echo java=missing
) else (
  echo java=present
)
call :check_docker
if errorlevel 1 (
  echo docker=missing
) else (
  echo docker=present
)
exit /b 0
