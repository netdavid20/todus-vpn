cmake_minimum_required(VERSION 3.22.1)
project(tun2socks)

# Descargamos hev-socks5-tunnel como header-only + fuente
add_library(hev_socks5_tunnel SHARED
    hev_socks5_tunnel.c
)

target_include_directories(hev_socks5_tunnel PRIVATE
    ${CMAKE_CURRENT_SOURCE_DIR}/include
)
