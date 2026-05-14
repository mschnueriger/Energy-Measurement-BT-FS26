import http from 'k6/http';
import { check, sleep } from 'k6';

export const options = {
    vus: 1,
    iterations: 20,
};

const baseUrl = __ENV.BASE_URL || 'http://localhost:8080';

export default function () {
    const ownerRes = http.get(`${baseUrl}/owners/1`);
    const newPetRes = http.get(`${baseUrl}/owners/1/pets/new`);
    const editPetRes = http.get(`${baseUrl}/owners/1/pets/1/edit`);

    check(ownerRes, {
        'owner details status is 200': (r) => r.status === 200,
    });

    check(newPetRes, {
        'new pet form status is 200': (r) => r.status === 200,
    });

    check(editPetRes, {
        'edit pet form status is 200': (r) => r.status === 200,
    });

    sleep(1);
}
