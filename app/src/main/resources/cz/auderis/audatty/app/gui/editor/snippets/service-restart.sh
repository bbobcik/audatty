#!/bin/sh
#~# audatty-snippet: service-restart
#~# name: Restart service
#~# description: Restart one service with the service manager of the platform.
#~# template-type: variables
if [ "$(id -u)" -ne 0 ] && command -v sudo >/dev/null 2>&1; then as_root=sudo; else as_root=; fi
case @@{platform_service_manager:?}@@ in
    systemd) $as_root systemctl restart @@{service_name:?}@@ ;;
    openrc) $as_root rc-service @@{service_name:?}@@ restart ;;
    *) $as_root service @@{service_name:?}@@ restart ;;
esac
