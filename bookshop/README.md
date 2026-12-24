# Bookshop · оформление заказа на Java 21

Четыре локальных микросервиса продают один вид книги по 125 ₽. В начале на складе три экземпляра. Оплата учебная. Заказ на 375 ₽ специально отклоняется, чтобы показать возврат товара на склад.

[Структура и сценарий защиты](STRUCTURE.md) · [ТЗ и все 11 домашних заданий](SPEC.md) · [Контракт Orders](contracts/orders.proto)

## Быстрый запуск

Понадобятся JDK 21 и свободные порты 8080–8083. Распакуйте архив и откройте терминал в папке bookshop рядом с pom.xml. Проверьте версии командами `java -version` и `javac -version`.

1. Если в папках сервисов уже есть target/*.jar, переходите к шагу 2. Для сборки исходников установите Maven 3.9 и выполните `mvn clean package` из корня проекта. Для первой сборки нужен интернет. В IntelliJ IDEA можно открыть корневой pom.xml, выбрать JDK 21 и запустить Maven → Lifecycle → package.
2. В Windows запустите `./run.cmd` из PowerShell. В Linux или macOS выполните `bash run.sh`. Дождитесь сообщения Started App у каждого сервиса. Проверка готовности — /health на каждом порту возвращает ok.
3. В другом терминале из этой же папки выполните `java Demo.java`. Это отдельная проверка четырёх запущенных процессов. При успехе последняя строка — PASS. Проверка изменяет данные, для повтора перезапустите все сервисы.
4. Остановка — Ctrl+C в терминале запуска, в Windows отдельно в каждом окне Java. Перезапуск очищает данные H2. После остановки одного процесса перезапустите весь комплект для нового демо.

У приложения интерфейс REST. Откройте в браузере список заказов http://127.0.0.1:8080/orders, остаток http://127.0.0.1:8081/stock, платежи http://127.0.0.1:8082/payments и уведомления http://127.0.0.1:8083/messages. Пустой массив до создания заказов ожидаем.

## Ручная проверка вместо Demo.java

Начните с чистого запуска. В Bash создайте заказ, скопируйте значение order_id из ответа и подставьте его вместо UUID.

```bash
curl -i -H 'Content-Type: application/json' -d '{"request_id":"my-1","qty":2}' http://127.0.0.1:8080/orders
curl -i -X POST http://127.0.0.1:8080/orders/UUID/confirm
curl -i http://127.0.0.1:8080/orders/UUID
curl -i 'http://127.0.0.1:8080/orders?status=paid&page=0&size=10'
curl -i -X POST http://127.0.0.1:8080/orders/UUID/cancel
```

В PowerShell идентификатор можно передать автоматически.

```powershell
$base = "http://127.0.0.1:8080/orders"
$order = Invoke-RestMethod -Method Post -Uri $base -ContentType "application/json" -Body '{"request_id":"my-1","qty":2}'
Invoke-RestMethod -Method Post -Uri "$base/$($order.order_id)/confirm"
Invoke-RestMethod -Uri "$base/$($order.order_id)"
```

Заказ на две книги переходит из draft в paid, сумма 25000 копеек. Повтор confirm вернёт тот же итог. Отмена после оплаты вернёт 409. Для следующего заказа используйте другой request_id.

## Запуск без скриптов

Выполните каждую команду в отдельном терминале из корня проекта.

```bash
java -jar inventory/target/inventory-1.0.jar
java -jar payments/target/payments-1.0.jar
java -jar notifications/target/notifications-1.0.jar
java -jar orders/target/orders-1.0.jar
```

Если порт занят, остановите предыдущий экземпляр. Адреса внутренних вызовов заданы в orders/Api.java в пакете edu.shop.orders. Для изменения портов обновите их вместе с application.properties и Demo.java.

## Сдача на GitHub

В репозиторий входят исходники, pom.xml, скрипты, Demo.java, Markdown и contracts. Папки target исключены через .gitignore. Проверяющий собирает проект из корня. В SPEC.md таблица первого раздела связывает требования с реализацией и схемами. В учебной версии нет авторизации, процессы слушают только 127.0.0.1. Используйте синтетические данные.
