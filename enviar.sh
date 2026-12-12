#!/data/data/com.termux/files/usr/bin/bash
# Envia o projeto pro GitHub (o GitHub gera o APK sozinho)
set -e
pkg install -y git >/dev/null 2>&1 || true
read -p "Usuario do GitHub: " U
read -p "Nome do repositorio (vazio, ja criado): " R
read -s -p "Token (nao aparece enquanto digita): " T; echo
git init -q
git config user.name "$U"
git config user.email "$U@users.noreply.github.com"
git add -A
git commit -q -m "NEXUS Mapper" || true
git branch -M main
git remote remove origin 2>/dev/null || true
git remote add origin "https://$U:$T@github.com/$U/$R.git"
git push -u origin main
echo
echo "Enviado! Abra github.com/$U/$R na aba Actions e espere o Build APK ficar verde."
