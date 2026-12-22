#!/bin/sh
#~# audatty-snippet: service-status
#~# name: Service status
#~# description: Show the state of one service with the service manager of the platform.
#~# template-type: variables
if [ "$(id -u)" -ne 0 ] && command -v sudo >/dev/null 2>&1; then as_root=sudo; else as_root=; fi
case @@{platform_service_manager:?}@@ in
    systemd) $as_root systemctl status --no-pager @@{service_name:?}@@ ;;
    openrc) $as_root rc-service @@{service_name:?}@@ status ;;
    *) $as_root service @@{service_name:?}@@ status ;;
esac
