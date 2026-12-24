$ErrorActionPreference = 'Stop'
$api = 'http://127.0.0.1:4217/api'
$login = Invoke-RestMethod "$api/auth/login" -Method Post -ContentType 'application/json' -Body '{"username":"admin","password":"admin123"}'
$headers = @{ Authorization = "Bearer $($login.accessToken)" }
$before = (Invoke-RestMethod "$api/dashboard" -Headers $headers).customers
$customer = Invoke-RestMethod "$api/customers" -Method Post -Headers $headers -ContentType 'application/json' -Body '{"firstName":"Integration","lastName":"Check"}'
$id = $customer.id
try {
    if ((Invoke-RestMethod "$api/dashboard" -Headers $headers).customers -ne ($before + 1)) { throw 'Incorrect count' }
    $plate = 'TEST-' + [guid]::NewGuid().ToString('N').Substring(0,8)
    $body = @{ customerId=$id; licensePlate=$plate; brand='Seat'; model='Leon'; year=2020; mileage=100; fuelType='PETROL' } | ConvertTo-Json
    $vehicle = Invoke-RestMethod "$api/vehicles" -Method Post -Headers $headers -ContentType 'application/json' -Body $body
    try {
        try {
            Invoke-RestMethod "$api/customers/$id" -Method Delete -Headers $headers
            throw 'Unexpected owner deletion'
        } catch {
            if ([int]$_.Exception.Response.StatusCode -ne 409) { throw }
        }
        $owner = Invoke-RestMethod "$api/customers/$id" -Headers $headers
        if ($owner.firstName -ne 'Integration') { throw 'Owner was not restored' }
    } finally {
        Invoke-RestMethod "$api/vehicles/$($vehicle.id)" -Method Delete -Headers $headers
    }
} finally {
    Invoke-RestMethod "$api/customers/$id" -Method Delete -Headers $headers
}
if ((Invoke-RestMethod "$api/dashboard" -Headers $headers).customers -ne $before) { throw 'Stale count' }
'Customer creation, vehicle assignment, conflict rollback and dashboard counts passed.'
