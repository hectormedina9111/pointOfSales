# -*- mode: ruby -*-
# vi: set ft=ruby :

# Máquina virtual Ubuntu con Docker para levantar central y dos tiendas, cada una con su web.
Vagrant.configure("2") do |config|
  config.vm.box = "bento/ubuntu-24.04"

  # El repositorio completo (backend/, frontend/, e2e/) queda disponible dentro de la VM en /vagrant.
  config.vm.synced_folder ".", "/vagrant"

  # Redes privadas (host-only): la VM tiene una IP por nodo, para simular tres máquinas
  # distintas (cada una con su web en el puerto 80 y su API en el 8080). Así no se ocupan
  # puertos de localhost, para no chocar con otras aplicaciones del equipo.
  # Central 192.168.56.10, tienda 1 192.168.56.11, tienda 2 192.168.56.12.
  # Se cambian con POS_CENTRAL_IP, POS_STORE1_IP y POS_STORE2_IP antes de "vagrant up".
  config.vm.network "private_network", ip: ENV.fetch("POS_CENTRAL_IP", "192.168.56.10")
  config.vm.network "private_network", ip: ENV.fetch("POS_STORE1_IP", "192.168.56.11")
  config.vm.network "private_network", ip: ENV.fetch("POS_STORE2_IP", "192.168.56.12")

  config.vm.provider "virtualbox" do |vb|
    vb.name = "medinasystems-pos"
    vb.memory = 8192
    vb.cpus = 4
    # La máquina virtual le pide los nombres (DNS) a Windows en lugar de usar ella misma los servidores DNS de la red.
    # En redes de empresa o con VPN, esos servidores no contestan a la máquina virtual y fallan las descargas de
    # imágenes de Docker ("lookup registry-1.docker.io ... i/o timeout").
    vb.customize ["modifyvm", :id, "--natdnshostresolver1", "on"]
  end

  # Instala Docker desde el repositorio oficial de Docker.
  config.vm.provision "shell", privileged: true, inline: <<-SHELL
    #!/bin/bash
    set -euo pipefail
    export DEBIAN_FRONTEND=noninteractive

    apt-get update
    apt-get install -y ca-certificates curl

    install -m 0755 -d /etc/apt/keyrings
    curl -fsSL https://download.docker.com/linux/ubuntu/gpg -o /etc/apt/keyrings/docker.asc
    chmod a+r /etc/apt/keyrings/docker.asc

    echo "deb [arch=$(dpkg --print-architecture) signed-by=/etc/apt/keyrings/docker.asc] https://download.docker.com/linux/ubuntu $(. /etc/os-release && echo "${UBUNTU_CODENAME:-$VERSION_CODENAME}") stable" \
      > /etc/apt/sources.list.d/docker.list

    apt-get update
    apt-get install -y docker-ce docker-ce-cli containerd.io docker-buildx-plugin docker-compose-plugin

    # Permite usar docker al usuario vagrant sin sudo (efectivo en la siguiente sesión).
    usermod -aG docker vagrant
  SHELL

  # Levanta el entorno en cada "vagrant up" o "vagrant reload".
  config.vm.provision "compose", type: "shell", run: "always", privileged: true, inline: <<-SHELL
    #!/bin/bash
    set -euo pipefail
    cd /vagrant
    # Entorno local: si no hay .env, se crea desde .env.example (valores de desarrollo).
    if [ ! -f .env ]; then cp .env.example .env; fi
    # Docker Compose deja el \r de un .env con finales de línea de Windows dentro de cada valor.
    sed -i 's/\r$//' .env
    docker compose --profile web up -d --build
  SHELL
end
