import http from 'k6/http';
import { check, sleep } from 'k6';

export const options = {
    vus: 1,
    iterations: 20,
};

const baseUrl = __ENV.BASE_URL || 'http://localhost:8080';

export default function () {
    const ownerRes = http.get(`${baseUrl}/owners/1`);
    const newVisitRes = http.get(`${baseUrl}/owners/1/pets/1/visits/new`);

    check(ownerRes, {
        'owner details status is 200': (r) => r.status === 200,
    });

    check(newVisitRes, {
        'new visit form status is 200': (r) => r.status === 200,
    });

    sleep(1);
}
