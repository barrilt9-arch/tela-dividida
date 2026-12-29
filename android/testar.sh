P=com.barrilt9.faustaotela
adb install -r teste.apk
foto() { adb exec-out screencap -p > saida/$1.png; }
abrir() { adb shell am force-stop $P; adb shell am start -n $P/.TelaActivity --es cima "$1" --es baixo "$2"; sleep 30; }
abrir https://m.youtube.com/ https://www.instagram.com/; foto 1
abrir https://m.facebook.com/ https://web.whatsapp.com/
adb shell input tap 1025 1355; sleep 25; foto 2
adb shell input swipe 540 1240 540 700 600; sleep 2; foto 3
abrir https://www.globo.com/ "receita de bolo"; foto 4
adb logcat -d -b crash > saida/crash.txt
